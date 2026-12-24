package dev.aether.ui;

import dev.aether.theme.ColorRgb;
import dev.aether.theme.ThemePalette;

/**
 * The menu's colour tokens, resolved from the worn {@link ThemePalette} each frame.
 * <p>
 * The mapping follows the reference grammar: the window sheet is the palette's
 * {@code surface}, cards/rows/inputs/the rail are {@code surfaceSoft}, titles use
 * {@code text} at full strength and descriptions blend it towards the surface, and
 * every interactive highlight is {@code accent}. Tokens are plain ARGB ints so the
 * vector layer and the font layer share one colour language.
 */
public final class UiTheme {

    private static int sheet = 0xFF101216;
    private static int sidebar = 0xFF15171C;
    private static int card = 0xFF1C1F26;
    private static int cardHover = 0xFF252932;
    private static int border = 0xFF2C3039;
    private static int accent = 0xFF6495ED;
    private static int text = 0xFFF0F2F5;
    private static int textSoft = 0xFF9298A5;
    private static int textFaint = 0xFF656B76;
    private static int edge = 0xFF2C3039;
    private static int toggleOff = 0xFF383D46;
    private static int error = 0xFFEF6464;
    private static int success = 0xFF76DC91;

    private UiTheme() {
    }

    /** Re-resolves every token from the worn palette. The screen calls this per frame. */
    public static void apply(ThemePalette palette) {
        apply(palette, 0);
    }

    /** Re-resolves every token from the worn palette with an optional custom accent ARGB (0 = palette default). */
    public static void apply(ThemePalette palette, int customAccentArgb) {
        if (palette == null) {
            return;
        }
        sheet = argb(palette.surface());
        card = argb(palette.surfaceSoft());
        int paletteAccent = argb(palette.accent());
        accent = (customAccentArgb & 0x00FFFFFF) != 0 ? (0xFF000000 | (customAccentArgb & 0xFFFFFF)) : paletteAccent;
        text = argb(palette.text());
        boolean light = luminance(sheet) > 140;
        if (sheet == 0xFF101216 && card == 0xFF1C1F26) {
            sidebar = 0xFF15171C;
            cardHover = 0xFF252932;
            border = 0xFF2C3039;
            textSoft = 0xFF9298A5;
            textFaint = 0xFF656B76;
            edge = 0xFF2C3039;
            toggleOff = 0xFF383D46;
        } else {
            sidebar = blend(sheet, card, 0.42F);
            cardHover = blend(card, text, light ? 0.05F : 0.07F);
            border = light ? 0x26000000 : blend(card, text, 0.10F);
            textSoft = blend(text, sheet, 0.36F);
            textFaint = blend(text, sheet, 0.56F);
            edge = border;
            toggleOff = blend(card, text, light ? 0.15F : 0.16F);
        }
    }

    public static int sheet() {
        return sheet;
    }

    public static int sidebar() {
        return sidebar;
    }

    public static int card() {
        return card;
    }

    /** A raised variant of the card surface for hover and pressed states. */
    public static int cardHover() {
        return cardHover;
    }

    public static int border() {
        return border;
    }

    public static int accent() {
        return accent;
    }

    /** The darker end of the accent gradient pair. */
    public static int accentDeep() {
        return blend(accent, sheet, 0.35F);
    }

    public static int text() {
        return text;
    }

    public static int textSoft() {
        return textSoft;
    }

    public static int textFaint() {
        return textFaint;
    }

    public static int edge() {
        return edge;
    }

    public static int toggleOff() {
        return toggleOff;
    }

    public static int toggleOn() {
        return accent;
    }

    public static int error() {
        return error;
    }

    public static int success() {
        return success;
    }

    /** Foreground that stays readable on the accent: dark ink on bright, light on dark. */
    public static int readableOn(int background) {
        int r = (background >> 16) & 0xFF;
        int g = (background >> 8) & 0xFF;
        int b = background & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000 > 150 ? 0xFF14202E : 0xFFF4F8FF;
    }

    public static int withAlpha(int argb, int alpha) {
        return ((Math.max(0, Math.min(255, alpha)) & 0xFF) << 24) | (argb & 0xFFFFFF);
    }

    public static int blend(int from, int to, float t) {
        t = Math.max(0.0F, Math.min(1.0F, t));
        int a = Math.round(((from >> 24) & 0xFF) + (((to >> 24) & 0xFF) - ((from >> 24) & 0xFF)) * t);
        int r = Math.round(((from >> 16) & 0xFF) + (((to >> 16) & 0xFF) - ((from >> 16) & 0xFF)) * t);
        int g = Math.round(((from >> 8) & 0xFF) + (((to >> 8) & 0xFF) - ((from >> 8) & 0xFF)) * t);
        int b = Math.round((from & 0xFF) + ((to & 0xFF) - (from & 0xFF)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int argb(ColorRgb rgb) {
        return 0xFF000000 | (rgb.red() << 16) | (rgb.green() << 8) | rgb.blue();
    }

    private static int luminance(int argb) {
        int r = (argb >> 16) & 0xFF;
        int g = (argb >> 8) & 0xFF;
        int b = argb & 0xFF;
        return (r * 299 + g * 587 + b * 114) / 1000;
    }
}
