package dev.aether.gui;

import java.util.HashMap;
import java.util.Map;

import dev.aether.forge189.font.AetherFontManager.Face;

/**
 * Cached text measurement for the menus.
 * <p>
 * {@link AetherFont#width} walks the string and {@link AetherFont#trim} repeats that walk per
 * character, which is fine once and wasteful at sixty frames a second. Every label the menus measure
 * is registered content (module names, option labels, theme names, HUD element names), so the results
 * are memoised: layout code asks once per label and width instead of once per frame.
 * <p>
 * The cache is bounded by that content, and {@link #clear()} drops it if a face is ever reloaded.
 */
public final class UiText {

    private static final Map<String, Float> WIDTHS = new HashMap<String, Float>();
    private static final Map<String, String> TRIMS = new HashMap<String, String>();

    private UiText() {
    }

    public static float width(float sizePx, Face face, String text) {
        String key = key(sizePx, face) + text;
        Float cached = WIDTHS.get(key);
        if (cached == null) {
            cached = Float.valueOf(AetherFont.width(sizePx, face, text));
            WIDTHS.put(key, cached);
        }
        return cached.floatValue();
    }

    public static String trim(float sizePx, Face face, String text, float maxWidth) {
        String key = key(sizePx, face) + Math.round(maxWidth) + "|" + text;
        String cached = TRIMS.get(key);
        if (cached == null) {
            cached = AetherFont.trim(sizePx, face, text, maxWidth);
            TRIMS.put(key, cached);
        }
        return cached;
    }

    public static String trim(float sizePx, String text, float maxWidth) {
        return trim(sizePx, Face.REGULAR, text, maxWidth);
    }

    public static void clear() {
        WIDTHS.clear();
        TRIMS.clear();
    }

    private static String key(float sizePx, Face face) {
        return face.name() + "|" + sizePx + "|";
    }
}
