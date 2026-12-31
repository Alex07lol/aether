package dev.aether.fabric.cosmetic;

import com.google.gson.JsonObject;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CapeModule;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Session;

/** Render-thread cache. Network and account verification run outside the render loop. */
public final class SharedCapes {
    private static final ExecutorService IO=Executors.newSingleThreadExecutor(task -> {
        Thread thread=new Thread(task,"Aether cape registry");
        thread.setDaemon(true);
        return thread;
    });
    private static final Map<UUID,Entry> players=new LinkedHashMap<>();
    private static final Map<String,CapeTexture> textures=new HashMap<>();
    private static boolean reading, requested, started;
    private static CapeSync sync = new CapeSync();
    private static long nextRead;
    private static Session owner;
    private static String status="";
    private static volatile boolean offlineLogin;
    private static boolean offlineServer, mirrorOffline;
    private static UUID accountId;
    private static Object world;

    public static void onLogin(boolean offline) {
        offlineLogin = offline;
    }

    private static final class Entry {
        final CapeIdentity identity;
        Entry(CapeIdentity identity) { this.identity = identity; }
        long seen, refresh;
        String value;
    }

    private SharedCapes() {}

    public static ResourceLocation override(AbstractClientPlayer player) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) return null;
        UUID uuid = player.getUniqueID();
        if (uuid == null) return null;
        if (uuid.equals(mc.thePlayer.getUniqueID())) return CapeManager.currentTexture(mc);
        String name = player.getGameProfile().getName();
        Entry entry=players.get(uuid);
        if (entry == null || !Objects.equals(name, entry.identity.name)) {
            if (entry == null && players.size() >= 256) return null;
            entry = new Entry(new CapeIdentity(uuid, name, offlineServer));
            players.put(uuid,entry);
        }
        entry.seen=System.currentTimeMillis();
        CapeTexture texture=textures.get(entry.value);
        return texture==null ? null : texture.current();
    }

    public static void tick(Minecraft mc) {
        if (mc == null) return;
        boolean offline = mc.theWorld != null && !mc.isSingleplayer() && offlineLogin;
        if (world != mc.theWorld || offlineServer != offline) {
            world = mc.theWorld;
            offlineServer = offline;
            players.clear();
            releaseUnused(mc);
            nextRead = 0;
        }
        // Publication must work even before another player's cape has rendered.
        syncEquipped(mc);
        if (players.isEmpty()) return;
        long now=System.currentTimeMillis();
        if (mc.theWorld==null) {
            players.clear();
            releaseUnused(mc);
            return;
        }
        if (reading || now<nextRead) return;
        nextRead=now+2000;
        if (players.values().removeIf(entry -> now-entry.seen>90000)) releaseUnused(mc);
        Map<UUID,Entry> batch=new LinkedHashMap<>();
        List<String> ids=new ArrayList<>();
        for (Map.Entry<UUID,Entry> pair:players.entrySet()) {
            Entry entry=pair.getValue();
            if (entry.refresh>now || now-entry.seen>5000) continue;
            CapeIdentity identity = entry.identity;
            if (ids.size() + (identity.alias == null ? 1 : 2) > 32) break;
            // Retry the first miss quickly while a new player is still publishing.
            entry.refresh = now + (entry.refresh == 0 ? 5000 : entry.value == null ? 20000 : 60000);
            batch.put(pair.getKey(),entry);
            ids.add(identity.primary);
            if (identity.alias != null) ids.add(identity.alias);
        }
        if (ids.isEmpty()) return;
        Set<String> known=new HashSet<>(textures.keySet());
        reading=true;
        IO.execute(() -> {
            try {
                JsonObject response=CapeRegistry.read(ids);
                Map<UUID,String> result=new HashMap<>();
                Map<String,CapeFrames> images=new HashMap<>();
                int pixels=0, downloads=0;
                for (UUID uuid:batch.keySet()) {
                    String key = batch.get(uuid).identity.resolve(response::has);
                    if (key == null) continue;
                    String value=response.get(key).getAsString();
                    if (!known.contains(value) && !images.containsKey(value)) {
                        if (pixels>=8388608 || (value.startsWith("hd:") && ++downloads>4)) continue;
                        try {
                            CapeFrames frames=CapeRegistry.fetch(key,value);
                            if (frames==null) continue;
                            pixels+=frames.pixels();
                            images.put(value,frames);
                        } catch (Exception ignored) { continue; }
                    }
                    result.put(uuid,value);
                }
                mc.addScheduledTask(() -> {
                    for (Map.Entry<UUID,Entry> pair:batch.entrySet()) {
                        if (players.get(pair.getKey())!=pair.getValue()) continue;
                        String value=result.get(pair.getKey());
                        if (value==null && pair.getValue().identity.resolve(response::has) != null) {
                            pair.getValue().refresh=System.currentTimeMillis()+10000;
                            continue;
                        }
                        if (value!=null && !textures.containsKey(value)) {
                            CapeFrames frames=images.get(value);
                            int used=0;
                            for(CapeTexture texture:textures.values()) used+=texture.frames.pixels();
                            if (frames==null || used+frames.pixels()>33554432) {
                                pair.getValue().value=null;
                                continue;
                            }
                            textures.put(value,new CapeTexture(mc,"aether-shared-cape",frames));
                        }
                        pair.getValue().value=value;
                        if (value != null) pair.getValue().refresh = System.currentTimeMillis() + 60000;
                    }
                    releaseUnused(mc);
                });
            } catch (Exception ignored) {
                // Keep cached textures, or fall back to the vanilla cape until the next refresh.
            } finally {
                mc.addScheduledTask(() -> { reading=false; });
            }
        });
    }

    private static void releaseUnused(Minecraft mc) {
        Set<String> used=new HashSet<>();
        for (Entry item:players.values()) used.add(item.value);
        textures.entrySet().removeIf(item -> {
            if (used.contains(item.getKey())) return false;
            item.getValue().release(mc);
            return true;
        });
    }

    public static boolean offline(Minecraft mc) {
        return CapeRegistry.offline(mc.getSession());
    }

    public static boolean canPublish(Minecraft mc) {
        if (offline(mc)) return mc.getSession().getUsername().matches("[A-Za-z0-9_]{3,16}");
        String token=mc.getSession().getToken();
        return token!=null && token.length()>16 && mc.getSession().getProfile().getId()!=null;
    }

    public static boolean autoShare() {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        return module != null && module.boolValue("autoShare", true);
    }

    public static void toggleSharing() {
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        if (module == null) return;
        module.setBoolValue("autoShare", !autoShare());
        requested = true;
    }

    static void selectionChanged() {
        if (autoShare()) requested = true;
    }

    public static String status(Minecraft mc) {
        if (owner == mc.getSession()) {
            if (sync.busy()) return "Updating…";
            if (!status.isEmpty()) return status;
        }
        if (!autoShare()) return "Private";
        return canPublish(mc) ? "Auto-share on" : "Check account name";
    }

    private static void syncEquipped(Minecraft mc) {
        if (mc == null || mc.getSession() == null) return;
        Session session = mc.getSession();
        if (owner != session) {
            if (owner != null) requested = false;
            owner = session;
            accountId = CapeRegistry.offline(session) ? null : session.getProfile().getId();
            mirrorOffline = false;
            sync = new CapeSync();
            status = "";
            started = false;
        }
        boolean multiplayer = mc.theWorld != null && mc.thePlayer != null && !mc.isSingleplayer();
        if (!started && !requested && !multiplayer) return;
        AbstractModule module = AbstractModule.getModule(CapeModule.ID);
        if (module == null) return;
        started = true;
        boolean sharing = autoShare();
        String selected = sharing && module.isEnabled() ? module.stringValue("selected", "midnight") : "";
        if (multiplayer && offlineServer && accountId != null && !mirrorOffline &&
                !accountId.equals(mc.thePlayer.getUniqueID()) && session.getUsername().matches("[A-Za-z0-9_]{3,16}")) {
            mirrorOffline = true;
            if (!selected.isEmpty()) requested = true;
        }
        long now = System.currentTimeMillis();
        sync.select(selected, now, requested);
        requested = false;
        if (!sync.waiting() || sync.busy()) return;
        if (!canPublish(mc)) {
            status = "Check account name or sign in";
            return;
        }
        String target = sync.take(now);
        if (target == null) return;
        File directory = CapeManager.directory(mc);
        CapeSync job = sync;
        boolean mirror = mirrorOffline;
        IO.execute(() -> {
            String message;
            boolean retry = false;
            try {
                String media = null;
                if (target.startsWith("local:")) {
                    File file = new File(directory, target.substring(6));
                    if (!directory.equals(file.getParentFile()) ||
                            !Files.isRegularFile(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                        throw new IOException("Missing cape");
                    }
                    media = CapeFrames.read(file).encode();
                }
                String desired = media == null ? target : CapeRegistry.mediaId(media);
                publishSelection(session, desired, media, mirror);
                message = target.isEmpty() ? "Sharing removed" : "Cape published";
            } catch (CapeFrames.TooLarge limit) {
                message = "Over 4.2 MB compressed";
            } catch (CapeRegistry.ClaimConflict conflict) {
                message = target.isEmpty() ? "No cape owned here" : "Name already claimed";
            } catch (Exception error) {
                retry = true;
                message = target.isEmpty() ? "Removal failed" : "Cape sync failed";
            }
            String result = message;
            boolean retryable = retry;
            mc.addScheduledTask(() -> {
                if (job != sync || session != mc.getSession()) return;
                if (job.finish(retryable, System.currentTimeMillis())) {
                    status = result + (job.waiting() ? " · Retrying" : "");
                }
            });
        });
    }

    // A server can replace a signed-in account's UUID. Only sign the account's own
    // canonical offline name, never an arbitrary identity supplied by a server.
    private static void publishSelection(Session session, String desired, String media, boolean mirror) throws Exception {
        boolean offline = CapeRegistry.offline(session);
        String name = session.getUsername();
        String offlineId = CapeRegistry.id(OfflineCapeKey.uuid(name));
        String primary = offline ? offlineId : CapeRegistry.id(session.getProfile().getId());
        // Remember which alias to keep updated or remove across restarts.
        File marker = new File(new File(System.getProperty("user.home"), ".aether/offline-capes"),
                primary + "-" + offlineId + ".linked");
        boolean linked = !offline && !primary.equals(offlineId) && (mirror || marker.isFile());
        JsonObject current = CapeRegistry.read(linked ? Arrays.asList(primary, offlineId)
                : Collections.singletonList(primary));
        Exception aliasError = null;
        if (linked) {
            try {
                if (!desired.equals(value(current, offlineId))) {
                    if (!desired.isEmpty()) {
                        Files.createDirectories(marker.toPath().getParent());
                        marker.createNewFile();
                    }
                    CapeRegistry.publishOffline(name, desired, media);
                }
                if (desired.isEmpty()) Files.deleteIfExists(marker.toPath());
            } catch (Exception error) {
                aliasError = error;
            }
        }
        if (!desired.equals(value(current, primary))) CapeRegistry.publish(session, desired, media);
        if (aliasError != null) throw aliasError;
    }

    private static String value(JsonObject current, String id) {
        return current.has(id) ? current.get(id).getAsString() : "";
    }
}
