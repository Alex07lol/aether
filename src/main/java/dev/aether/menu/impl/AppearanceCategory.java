package dev.aether.menu.impl;

import dev.aether.config.property.Property;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.menu.AetherMenuScreen;
import dev.aether.menu.MenuCategory;
import dev.aether.menu.comp.OptionPanel;
import dev.aether.theme.ColorRgb;
import dev.aether.theme.ThemeDefinition;
import dev.aether.theme.ThemePalette;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiTheme;

/**
 * The Appearance category: the theme wardrobe, as cards carrying each palette's own colours.
 * <p>
 * The page has no table of its own. It reads the worn theme from the client {@link
 * dev.aether.config.ConfigSchema}'s {@code theme} property and writes back through {@code
 * AetherClient.setClientProperty}, the same value the Settings page's theme choice edits - so a
 * palette picked here is persisted by the same path and both screens always agree.
 * <p>
 * The header action restores the default palette; every card is a theme the manager registered.
 */
public final class AppearanceCategory extends MenuCategory {

    private static final Face FACE = Face.MEDIUM;

    /** Distance from the content top to the section header. */
    private static final float TOP = 8.0F;
    private static final float CARD_H = 58.0F;
    private static final float CARD_GAP = 8.0F;
    /** Below this content width the grid drops to a single column. */
    private static final float TWO_COLUMN_MIN_W = 300.0F;
    private static final float CARD_RADIUS = 9.0F;
    private static final float CARD_PAD = 12.0F;
    private static final float SWATCH = 34.0F;
    private static final float SWATCH_RADIUS = 8.0F;
    /** The inset of the soft inner square, and the accent dot at its centre. */
    private static final float SWATCH_INSET = 5.0F;
    private static final float SWATCH_INNER_RADIUS = 4.0F;
    private static final float DOT_RADIUS = 5.0F;
    private static final float TITLE_SIZE = 11.0F;
    private static final float TITLE_TOP = 13.0F;
    private static final int CARD_ALPHA = 235;
    /** The "worn" pill on the active card. */
    private static final float BADGE_W = 34.0F;
    private static final float BADGE_H = 12.0F;
    private static final float BADGE_SIZE = 6.0F;
    private static final float BADGE_TOP = 12.0F;
    /** Gap between the grid and the summary of the palette in use. */
    private static final float SUMMARY_GAP = 22.0F;
    private static final float SUMMARY_NAME_TOP = 4.0F;
    private static final float SUMMARY_TEXT_TOP = 20.0F;
    private static final float SUMMARY_H = 34.0F;
    private static final float SUMMARY_SWATCH = 12.0F;
    private static final float SUMMARY_SWATCH_GAP = 6.0F;
    private static final float SUMMARY_TEXT_RIGHT = 90.0F;

    public AppearanceCategory(AetherMenuScreen screen, dev.aether.AetherClient client) {
        super(screen, client);
    }

    @Override
    public String title() {
        return "Appearance";
    }

    /* ── geometry ───────────────────────────────────────────────────────── */

    private int columns() {
        return innerW() >= TWO_COLUMN_MIN_W ? 2 : 1;
    }

    private float cardW() {
        int columns = columns();
        return (innerW() - CARD_GAP * (columns - 1)) / columns;
    }

    private float pageTop() {
        return contentY() + TOP - scroll;
    }

    /** The card at {@code index} in reading order; drawing and clicking use this box. */
    private Rect cardRect(int index) {
        int columns = columns();
        float w = cardW();
        return new Rect(innerX() + (index % columns) * (w + CARD_GAP),
            pageTop() + OptionPanel.SECTION_H + (index / columns) * (CARD_H + CARD_GAP), w, CARD_H);
    }

    private int rows(int count) {
        int columns = Math.max(1, columns());
        return (count + columns - 1) / columns;
    }

    private float summaryTop(int count) {
        return pageTop() + OptionPanel.SECTION_H + rows(count) * (CARD_H + CARD_GAP) + SUMMARY_GAP;
    }

    /* ── model ──────────────────────────────────────────────────────────── */

    /** The client schema's theme property, or null in a build without one. */
    private Property themeProperty() {
        return client.clientSchema().find("theme");
    }

    /** The worn theme's display name, read from the typed property both screens share. */
    private String activeName() {
        Property property = themeProperty();
        return property == null ? client.themes().active().name() : String.valueOf(property.value());
    }

    /** Wears a palette through the typed property, which persists it and refreshes the schema. */
    private void wear(String id) {
        ThemeDefinition theme = client.themes().definitionOf(id);
        String name = theme == null ? id : theme.name();
        if (name == null || name.equals(activeName())) {
            return;
        }
        client.setClientProperty("theme", name);
        saveQuietly();
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    @Override
    public void draw(double mx, double my) {
        ThemeDefinition[] themes = client.themes().themes();
        float px = innerX();
        float pw = innerW();
        float top = pageTop();

        setContentHeight(TOP + OptionPanel.SECTION_H + rows(themes.length) * (CARD_H + CARD_GAP)
            + SUMMARY_GAP + OptionPanel.SECTION_H + SUMMARY_H);

        clipContent();
        try {
            OptionPanel.section(px, top, pw, "Palette");
            for (int i = 0; i < themes.length; i++) {
                drawCard(themes[i], cardRect(i), mx, my);
            }
            drawSummary(summaryTop(themes.length), px, pw, mx, my);
        } finally {
            UiCanvas.clearScissor();
        }
    }

    private void drawCard(ThemeDefinition theme, Rect card, double mx, double my) {
        boolean active = theme.name().equals(activeName());
        boolean hot = card.contains(mx, my);
        ThemePalette palette = theme.palette();

        UiCanvas.roundRect(card.x, card.y, card.w, card.h, CARD_RADIUS,
            hot ? UiTheme.cardHover() : UiTheme.withAlpha(UiTheme.card(), CARD_ALPHA));

        float sx = card.x + CARD_PAD;
        float sy = card.y + (card.h - SWATCH) / 2.0F;
        UiCanvas.roundRect(sx, sy, SWATCH, SWATCH, SWATCH_RADIUS, argb(palette.surface()));
        UiCanvas.roundRect(sx + SWATCH_INSET, sy + SWATCH_INSET,
            SWATCH - SWATCH_INSET * 2.0F, SWATCH - SWATCH_INSET * 2.0F,
            SWATCH_INNER_RADIUS, argb(palette.surfaceSoft()));
        UiCanvas.circle(sx + SWATCH / 2.0F, sy + SWATCH / 2.0F, DOT_RADIUS, argb(palette.accent()));

        float textX = sx + SWATCH + CARD_PAD;
        float textW = card.x + card.w - textX - CARD_PAD - (active ? BADGE_W + 6.0F : 0.0F);
        AetherFont.draw(TITLE_SIZE, FACE,
            UiText.trim(TITLE_SIZE, FACE, theme.name(), textW),
            textX, card.y + TITLE_TOP, active ? UiTheme.text() : UiTheme.textSoft());

        if (active) {
            drawBadge(card);
        }
    }

    private void drawBadge(Rect card) {
        float x = card.x + card.w - CARD_PAD - BADGE_W;
        UiCanvas.roundRect(x, card.y + BADGE_TOP, BADGE_W, BADGE_H, BADGE_H / 2.0F,
            UiTheme.withAlpha(UiTheme.accent(), 220));
        AetherFont.drawCentered(BADGE_SIZE, FACE, "WORN", x,
            card.y + BADGE_TOP + (BADGE_H - AetherFont.height(BADGE_SIZE)) / 2.0F, BADGE_W,
            UiTheme.readableOn(UiTheme.accent()));
    }

    private void drawSummary(float top, float px, float pw, double mx, double my) {
        OptionPanel.section(px, top, pw, "In use");

        ThemeDefinition active = client.themes().active();
        float y = top + OptionPanel.SECTION_H;
        AetherFont.draw(TITLE_SIZE, FACE,
            UiText.trim(TITLE_SIZE, FACE, active.name(), pw - SUMMARY_TEXT_RIGHT),
            px + OptionPanel.ROW_INSET, y + SUMMARY_NAME_TOP, UiTheme.text());
        AetherFont.draw(7.0F,
            "This palette colours the menu, the HUD and every overlay.",
            px + OptionPanel.ROW_INSET, y + SUMMARY_TEXT_TOP, UiTheme.textFaint());

        ThemePalette palette = active.palette();
        int[] colours = {argb(palette.surface()), argb(palette.surfaceSoft()), argb(palette.accent())};
        float swatchX = px + pw - OptionPanel.ROW_INSET
            - colours.length * SUMMARY_SWATCH - (colours.length - 1) * SUMMARY_SWATCH_GAP;
        for (int i = 0; i < colours.length; i++) {
            UiCanvas.roundRect(swatchX + i * (SUMMARY_SWATCH + SUMMARY_SWATCH_GAP),
                y + SUMMARY_NAME_TOP, SUMMARY_SWATCH, SUMMARY_SWATCH,
                SUMMARY_SWATCH / 2.0F, colours[i]);
        }
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    public boolean click(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        ThemeDefinition[] themes = client.themes().themes();
        for (int i = 0; i < themes.length; i++) {
            if (cardRect(i).contains(mx, my)) {
                wear(themes[i].id());
                return true;
            }
        }
        return true;
    }

    /* ── headless test / visual-debug hooks ─────────────────────────────── */

    /** Wears the theme at {@code index}, for the screenshot walker. */
    public void debugSelect(int index) {
        ThemeDefinition[] themes = client.themes().themes();
        if (index >= 0 && index < themes.length) {
            client.setClientProperty("theme", themes[index].name());
            saveQuietly();
        }
    }

    /** @return the palette's colour as an opaque ARGB int. */
    private static int argb(ColorRgb colour) {
        return 0xFF000000 | (colour.red() << 16) | (colour.green() << 8) | colour.blue();
    }
}
