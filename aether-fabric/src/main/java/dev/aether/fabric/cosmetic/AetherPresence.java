package dev.aether.fabric.cosmetic;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;

/**
 * Tracks live active Aether users in-world via periodic heartbeats and batch presence queries.
 * Only players currently online (with an active heartbeat within the server TTL) show the
 * small Aether emblem next to their username.
 */
public final class AetherPresence {

    private static final String BASE = "https://aether-capes.aakashgalex07.workers.dev/v1/presence/";
    private static final ResourceLocation EMBLEM = new ResourceLocation("aether", "menu/aether-emblem.png");
    private static final Gson JSON = new Gson();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(task -> {
        Thread t = new Thread(task, "Aether-Presence");
        t.setDaemon(true);
        return t;
    });

    private static final long HEARTBEAT_MS = 45_000L;
    private static final long QUERY_INTERVAL_MS = 10_000L;
    private static final long ACTIVE_TTL_MS = 90_000L;
    private static final long RECHECK_MS = 20_000L;
    private static final long BACKOFF_MS = 60_000L;

    private static final Map<UUID, Long> ACTIVE_UNTIL = new ConcurrentHashMap<UUID, Long>();
    private static final Map<UUID, Long> NEXT_CHECK = new ConcurrentHashMap<UUID, Long>();

    private static UUID selfUuid;
    private static long nextHeartbeatMs;
    private static long nextQueryMs;
    private static long backoffUntilMs;
    private static volatile boolean querying;

    private AetherPresence() {}

    public static boolean isOnline(UUID uuid) {
        if (uuid == null) return false;
        if (uuid.equals(selfUuid)) return true;
        Long until = ACTIVE_UNTIL.get(uuid);
        return until != null && until > System.currentTimeMillis();
    }

    public static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            if (selfUuid != null) {
                final String leaving = hexId(selfUuid);
                selfUuid = null;
                ACTIVE_UNTIL.clear();
                NEXT_CHECK.clear();
                nextHeartbeatMs = 0L;
                IO.execute(() -> postJson("leave", "{\"id\":\"" + leaving + "\"}"));
            }
            return;
        }

        UUID currentSelf = mc.thePlayer.getUniqueID();
        if (!currentSelf.equals(selfUuid)) {
            selfUuid = currentSelf;
            nextHeartbeatMs = 0L;
        }

        if (now < backoffUntilMs) return;

        if (now >= nextHeartbeatMs) {
            nextHeartbeatMs = now + HEARTBEAT_MS;
            final String selfHex = hexId(currentSelf);
            IO.execute(() -> {
                int code = postJson("heartbeat", "{\"id\":\"" + selfHex + "\"}");
                if (code == 404 || code == 429) {
                    backoffUntilMs = System.currentTimeMillis() + BACKOFF_MS;
                }
            });
        }

        if (querying || now < nextQueryMs) return;
        nextQueryMs = now + QUERY_INTERVAL_MS;

        final List<UUID> batch = new ArrayList<UUID>();
        final List<String> hexIds = new ArrayList<String>();
        for (Object raw : mc.theWorld.playerEntities) {
            if (!(raw instanceof EntityPlayer)) continue;
            UUID id = ((EntityPlayer) raw).getUniqueID();
            if (id == null || id.equals(currentSelf)) continue;
            Long next = NEXT_CHECK.get(id);
            if (next != null && next > now) continue;
            NEXT_CHECK.put(id, now + RECHECK_MS);
            batch.add(id);
            hexIds.add(hexId(id));
            if (batch.size() >= 32) break;
        }
        if (hexIds.isEmpty()) return;

        querying = true;
        IO.execute(() -> {
            try {
                JsonObject res = postJsonRead(JSON.toJson(hexIds));
                if (res != null) {
                    long exp = System.currentTimeMillis() + ACTIVE_TTL_MS;
                    for (UUID id : batch) {
                        if (res.has(hexId(id)) && res.get(hexId(id)).getAsBoolean()) {
                            ACTIVE_UNTIL.put(id, exp);
                        } else {
                            ACTIVE_UNTIL.remove(id);
                        }
                    }
                }
            } finally {
                querying = false;
            }
        });
    }

    /** Renders the small Aether emblem quad in world/nametag or 2D GUI coordinates. */
    public static void drawBadge(Minecraft mc, float x, float y, float size) {
        if (mc == null || mc.getTextureManager() == null) return;
        mc.getTextureManager().bindTexture(EMBLEM);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + size, 0.0D).tex(0.0D, 1.0D).endVertex();
        wr.pos(x + size, y + size, 0.0D).tex(1.0D, 1.0D).endVertex();
        wr.pos(x + size, y, 0.0D).tex(1.0D, 0.0D).endVertex();
        wr.pos(x, y, 0.0D).tex(0.0D, 0.0D).endVertex();
        tess.draw();
    }

    private static String hexId(UUID uuid) {
        return uuid.toString().replace("-", "");
    }

    private static int postJson(String endpoint, String body) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE + endpoint).openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(4000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            return conn.getResponseCode();
        } catch (Exception ignored) {
            return -1;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static JsonObject postJsonRead(String body) {
        HttpURLConnection conn = null;
        try {
            conn = (HttpURLConnection) new URL(BASE + "read").openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(4000);
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setDoOutput(true);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = conn.getResponseCode();
            if (code == 404 || code == 429) {
                backoffUntilMs = System.currentTimeMillis() + BACKOFF_MS;
                return null;
            }
            if (code != 200) return null;
            try (InputStreamReader reader = new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8)) {
                return new JsonParser().parse(reader).getAsJsonObject();
            }
        } catch (Exception ignored) {
            return null;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }
}
