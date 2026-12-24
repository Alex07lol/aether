package dev.aether.fabric.cosmetic;

import com.google.gson.JsonObject;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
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
    private static boolean reading, publishing;
    private static long nextRead;
    private static Session owner;
    private static String status="";
    private static final class Entry {
        long seen, refresh;
        String value;
    }

    private SharedCapes() {}

    public static ResourceLocation texture(UUID uuid) {
        Entry entry=players.get(uuid);
        if (entry==null) {
            if (players.size()>=256) return null;
            entry=new Entry();
            players.put(uuid,entry);
        }
        entry.seen=System.currentTimeMillis();
        CapeTexture texture=textures.get(entry.value);
        return texture==null ? null : texture.current();
    }

    public static void tick(Minecraft mc) {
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
            entry.refresh=now+(entry.value==null ? 20000 : 60000);
            batch.put(pair.getKey(),entry);
            ids.add(CapeRegistry.id(pair.getKey()));
            if (batch.size()==32) break;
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
                    String key=CapeRegistry.id(uuid);
                    if (!response.has(key)) continue;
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
                        if (value==null && response.has(CapeRegistry.id(pair.getKey()))) {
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

    public static String status(Minecraft mc) {
        if (!canPublish(mc)) return "Check account name";
        if (publishing) return "Updating…";
        return owner==mc.getSession() && !status.isEmpty() ? status : offline(mc) ? "Offline · "+mc.getSession().getUsername() : "Ready to share";
    }

    public static void publish(Minecraft mc,CapeManager.Cape cape,CapeFrames frames) {
        if (publishing || !canPublish(mc)) return;
        Session session=mc.getSession();
        owner=session;
        publishing=true;
        IO.execute(() -> {
            String message;
            try {
                String media=cape!=null && cape.file!=null ? frames.encode() : null;
                CapeRegistry.publish(session,cape==null ? "" : cape.id,media);
                message=cape==null ? "Sharing removed" : "Cape published";
            } catch (CapeFrames.TooLarge limit) {
                message="Over 4.2 MB compressed";
            } catch (CapeRegistry.ClaimConflict conflict) {
                message=cape==null ? "No cape owned here" : "Name already claimed";
            } catch (Exception error) {
                message=CapeRegistry.offline(session) ? "Failed. Try again" : "Failed. Retry sign-in";
            }
            String result=message;
            mc.addScheduledTask(() -> {
                status=result;
                publishing=false;
            });
        });
    }
}
