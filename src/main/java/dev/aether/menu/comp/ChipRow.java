package dev.aether.menu.comp;

import java.util.ArrayList;
import java.util.List;

import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiTheme;

/**
 * The filter chip row: one line of rounded labels where exactly one is active, plus a right-aligned
 * switch that reads as an action rather than a filter.
 * <p>
 * Mods, Profiles and the HUD inspector all filter with the same row, so the layout, the type and the
 * hit zones live here instead of in each screen.
 */
public final class ChipRow {

    private static final Face FACE = Face.MEDIUM;

    private static final float HEIGHT = 18.0F;
    private static final float RADIUS = 6.0F;
    /** Horizontal padding inside a chip. */
    private static final float PAD = 20.0F;
    private static final float GAP = 5.0F;
    /** The sort switch gets extra padding so it reads as a separate action. */
    private static final float SWITCH_PAD = 12.0F;
    private static final float CHIP_TEXT = 8.5F;
    private static final float SWITCH_TEXT = 8.0F;

    /** One placed chip; {@code index} is its position in the labels it was built from. */
    public static final class Chip {
        public final String label;
        public final Rect rect;
        public final int index;

        Chip(String label, Rect rect, int index) {
            this.label = label;
            this.rect = rect;
            this.index = index;
        }
    }

    private ChipRow() {
    }

    /**
     * Places {@code labels} left to right from {@code left}, starting at {@code top}.
     *
     * @return one chip per label, in the same order
     */
    public static List<Chip> layout(float left, float top, List<String> labels) {
        List<Chip> chips = new ArrayList<Chip>(labels.size());
        float x = left;
        for (int i = 0; i < labels.size(); i++) {
            String label = labels.get(i);
            float w = width(label);
            chips.add(new Chip(label, new Rect(x, top, w, HEIGHT), i));
            x += w + GAP;
        }
        return chips;
    }

    /** The sort switch at the right end of the same row. */
    public static Rect switchRect(float left, float width, float top, String label) {
        float w = width(label) + SWITCH_PAD;
        return new Rect(left + width - w, top, w, HEIGHT);
    }

    public static void draw(Chip chip, boolean active, double mx, double my) {
        boolean hot = !active && chip.rect.contains(mx, my);
        if (active) {
            UiCanvas.gradientRoundRect(chip.rect.x, chip.rect.y, chip.rect.w, chip.rect.h, RADIUS,
                UiTheme.withAlpha(UiTheme.accent(), 240), UiTheme.withAlpha(UiTheme.accentDeep(), 240));
        } else {
            UiCanvas.roundRect(chip.rect.x, chip.rect.y, chip.rect.w, chip.rect.h, RADIUS,
                UiTheme.withAlpha(UiTheme.card(), hot ? 255 : 215));
        }
        label(chip.rect, chip.label, CHIP_TEXT,
            active ? UiTheme.readableOn(UiTheme.accent()) : hot ? UiTheme.text() : UiTheme.textSoft());
    }

    /** Draws the flat sort switch. */
    public static void drawSwitch(Rect rect, String label, double mx, double my) {
        boolean hot = rect.contains(mx, my);
        UiCanvas.roundRect(rect.x, rect.y, rect.w, rect.h, RADIUS,
            UiTheme.withAlpha(UiTheme.card(), hot ? 255 : 210));
        label(rect, label, SWITCH_TEXT, hot ? UiTheme.textSoft() : UiTheme.textFaint());
    }

    /** Centres {@code text} in {@code rect} at the given size and colour. */
    private static void label(Rect rect, String text, float size, int colour) {
        float textW = UiText.width(size, FACE, text);
        AetherFont.draw(size, FACE, text, rect.x + (rect.w - textW) / 2.0F,
            rect.y + (rect.h - AetherFont.height(size)) / 2.0F, colour);
    }

    /** @return the index of the chip under the cursor, or -1. */
    public static int hit(List<Chip> chips, double mx, double my) {
        for (Chip chip : chips) {
            if (chip.rect.contains(mx, my)) {
                return chip.index;
            }
        }
        return -1;
    }

    private static float width(String label) {
        return UiText.width(CHIP_TEXT, FACE, label) + PAD;
    }
}
