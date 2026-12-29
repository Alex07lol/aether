package dev.aether.fabric.font;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;

import java.awt.Font;
import java.io.File;
import java.io.FileInputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Centralized font manager supporting built-in Minecraft font, system fonts,
 * and imported TTF/OTF files under {@code <gameDir>/aether/fonts/}.
 */
public final class AetherFontManager {

    private static final int MAX_CACHED_ATLASES = 8;
    private static final Map<String, AetherFontRenderer> CACHE =
        new LinkedHashMap<String, AetherFontRenderer>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, AetherFontRenderer> eldest) {
                if (size() > MAX_CACHED_ATLASES) {
                    eldest.getValue().dispose();
                    return true;
                }
                return false;
            }
        };

    private static final Map<String, Font> REGISTERED_FONTS = new LinkedHashMap<String, Font>();
    private static boolean discovered;

    private AetherFontManager() {}

    private static void registerBundled(String name, String fileName) {
        try (java.io.InputStream in = AetherFontManager.class.getResourceAsStream("/assets/aether/fonts/" + fileName)) {
            if (in != null) {
                REGISTERED_FONTS.put(name, Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(18.0F));
            }
        } catch (Throwable ignored) {
        }
    }

    public static synchronized void discover(File gameDir) {
        if (discovered) return;
        discovered = true;
        REGISTERED_FONTS.put("SansSerif", new Font("SansSerif", Font.PLAIN, 18));
        REGISTERED_FONTS.put("Monospaced", new Font("Monospaced", Font.PLAIN, 18));
        registerBundled("Plus Jakarta Sans", "PlusJakartaSans-Medium.ttf");
        registerBundled("Poppins", "Poppins-SemiBold.ttf");
        registerBundled("Tektur", "Tektur-SemiBold.ttf");
        registerBundled("JetBrains Mono", "JetBrainsMono-Medium.ttf");
        registerBundled("Inter", "Inter-Medium.ttf");
        if (gameDir == null) return;
        File fontsDir = new File(new File(gameDir, "aether"), "fonts");
        if (!fontsDir.isDirectory()) {
            fontsDir.mkdirs();
            return;
        }
        File[] files = fontsDir.listFiles();
        if (files == null) return;
        for (File file : files) {
            if (!file.isFile() || file.length() <= 0L || file.length() > 8L * 1024L * 1024L) continue;
            String lower = file.getName().toLowerCase(Locale.ROOT);
            int type = lower.endsWith(".ttf") ? Font.TRUETYPE_FONT
                : lower.endsWith(".otf") ? Font.TRUETYPE_FONT : -1;
            if (type < 0) continue;
            try (FileInputStream in = new FileInputStream(file)) {
                Font loaded = Font.createFont(type, in).deriveFont(18.0F);
                String name = file.getName().substring(0, file.getName().lastIndexOf('.'));
                REGISTERED_FONTS.put(name, loaded);
            } catch (Throwable ignored) {
                // Skip invalid font files cleanly
            }
        }
    }

    public static synchronized List<String> availableFontNames() {
        List<String> names = new ArrayList<String>();
        names.add("Minecraft");
        names.addAll(REGISTERED_FONTS.keySet());
        return names;
    }

    public static synchronized AetherFontRenderer get(String family, int sizePx) {
        if (family == null || family.isEmpty() || "Minecraft".equalsIgnoreCase(family)) {
            return null;
        }
        int clampedSize = Math.max(10, Math.min(36, sizePx));
        String key = family + "@" + clampedSize;
        AetherFontRenderer cached = CACHE.get(key);
        if (cached != null) return cached;

        Font base = REGISTERED_FONTS.get(family);
        if (base == null) {
            base = new Font(family, Font.PLAIN, clampedSize);
        } else {
            base = base.deriveFont((float) clampedSize);
        }
        try {
            AetherFontRenderer renderer = new AetherFontRenderer(base);
            CACHE.put(key, renderer);
            return renderer;
        } catch (Throwable ignored) {
            return null;
        }
    }

    public static int stringWidth(Minecraft mc, String family, int sizePx, String text) {
        AetherFontRenderer custom = get(family, sizePx);
        if (custom != null) return custom.getStringWidth(text);
        FontRenderer vanilla = mc != null ? mc.fontRendererObj : null;
        return vanilla != null ? vanilla.getStringWidth(text) : 0;
    }

    public static int drawString(Minecraft mc, String family, int sizePx, String text,
                                 float x, float y, int color, boolean shadow) {
        AetherFontRenderer custom = get(family, sizePx);
        if (custom != null) {
            return shadow ? custom.drawStringWithShadow(text, x, y, color)
                : custom.drawString(text, x, y, color);
        }
        FontRenderer vanilla = mc != null ? mc.fontRendererObj : null;
        if (vanilla == null) return (int) x;
        return shadow ? vanilla.drawStringWithShadow(text, x, y, color)
            : vanilla.drawString(text, (int) x, (int) y, color);
    }

    public static synchronized void invalidateAll() {
        for (AetherFontRenderer r : CACHE.values()) {
            r.dispose();
        }
        CACHE.clear();
        discovered = false;
    }
}
