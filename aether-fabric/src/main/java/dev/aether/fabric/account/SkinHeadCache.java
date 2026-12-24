package dev.aether.fabric.account;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import javax.imageio.ImageIO;

/**
 * Fetches and caches 2D Minecraft player skin heads asynchronously for in-game UI.
 */
public final class SkinHeadCache {

    private static final ConcurrentHashMap<String, BufferedImage> CACHE = new ConcurrentHashMap<String, BufferedImage>();
    private static final Set<String> PENDING = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger VERSION = new AtomicInteger();
    private static final BufferedImage FALLBACK = createFallback();

    private SkinHeadCache() {}

    public static int version() {
        return VERSION.get();
    }

    public static BufferedImage get(String name, String uuid) {
        String cleanUuid = uuid == null ? "" : uuid.trim().replace("-", "");
        boolean validUuid = cleanUuid.length() == 32 && cleanUuid.matches("[0-9a-fA-F]{32}");
        String cleanName = name == null ? "" : name.trim();
        boolean validName = cleanName.matches("[A-Za-z0-9_]{3,16}") && !"Player".equals(cleanName);
        String target = validUuid ? cleanUuid : (validName ? cleanName : null);
        if (target == null) return FALLBACK;

        String key = target.toLowerCase(Locale.ROOT);
        BufferedImage cached = CACHE.get(key);
        if (cached != null) return cached;

        if (PENDING.add(key)) {
            Thread t = new Thread(() -> {
                try {
                    BufferedImage fetched = fetch(target);
                    if (fetched != null) {
                        CACHE.put(key, fetched);
                        VERSION.incrementAndGet();
                    }
                } finally {
                    PENDING.remove(key);
                }
            }, "Aether-SkinHead-" + key);
            t.setDaemon(true);
            t.start();
        }
        return FALLBACK;
    }

    private static BufferedImage fetch(String target) {
        String[] urls = {
            "https://mc-heads.net/avatar/" + target + "/64",
            "https://minotar.net/helm/" + target + "/64.png"
        };
        for (String spec : urls) {
            HttpURLConnection conn = null;
            try {
                conn = (HttpURLConnection) new URL(spec).openConnection();
                conn.setConnectTimeout(4000);
                conn.setReadTimeout(6000);
                conn.setRequestProperty("User-Agent", "AetherClient/1.8.9");
                if (conn.getResponseCode() != 200) continue;
                try (InputStream in = conn.getInputStream()) {
                    BufferedImage img = ImageIO.read(in);
                    if (img != null && img.getWidth() > 0 && img.getHeight() > 0) {
                        return img;
                    }
                }
            } catch (Exception ignored) {
            } finally {
                if (conn != null) conn.disconnect();
            }
        }
        return null;
    }

    private static BufferedImage createFallback() {
        BufferedImage img = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0xFFC99875, true));
        g.fillRect(0, 0, 8, 8);
        g.setColor(new Color(0xFF3F2A1B, true));
        g.fillRect(0, 0, 8, 1);
        g.fillRect(0, 1, 1, 2);
        g.fillRect(7, 1, 1, 2);
        g.setColor(new Color(0xFFF4F6F8, true));
        g.fillRect(1, 4, 2, 1);
        g.fillRect(5, 4, 2, 1);
        g.setColor(new Color(0xFF4B3A86, true));
        g.fillRect(2, 4, 1, 1);
        g.fillRect(5, 4, 1, 1);
        g.setColor(new Color(0xFFA6745A, true));
        g.fillRect(3, 5, 2, 1);
        g.setColor(new Color(0xFF6B4534, true));
        g.fillRect(2, 6, 4, 1);
        g.fillRect(3, 7, 2, 1);
        g.dispose();
        return img;
    }
}
