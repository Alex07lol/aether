package dev.aether.menu;

import dev.aether.AetherClient;
import dev.aether.gui.AetherFont;
import dev.aether.ui.CommandPalette;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;

import java.util.List;

/**
 * The Ctrl+K overlay: a search field and a ranked list drawn over the menu's content area.
 * <p>
 * This is presentation only. The ranking, the entry list and what each entry means live in
 * {@link CommandPalette}, which is Minecraft-free and unit tested; this class turns keystrokes into
 * query changes and a selection into a navigation call on the menu it belongs to.
 * <p>
 * It draws inside the menu's existing vector batch and clip, so it inherits the theme tokens, the
 * intro scale and the GUI-scale conversion without a second surface to keep in step.
 */
final class CommandPaletteView {

    private static final float MAX_HEIGHT = 196.0F;
    private static final float ROW_HEIGHT = 22.0F;
    private static final float PADDING = 8.0F;
    private static final int VISIBLE_ROWS = 6;

    private final AetherMenuScreen screen;
    private final AetherClient client;
    private final CommandPalette palette;

    private boolean open;
    private int scrollOffset;

    CommandPaletteView(AetherMenuScreen screen, AetherClient client) {
        this.screen = screen;
        this.client = client;
        this.palette = client.palette();
    }

    boolean isOpen() {
        return open;
    }

    void open() {
        this.open = true;
        this.scrollOffset = 0;
        palette.reset();
    }

    void close() {
        this.open = false;
        this.scrollOffset = 0;
    }

    /** Toggles the overlay; used by Ctrl+K. */
    void toggle() {
        if (open) {
            close();
        } else {
            open();
        }
    }

    /* ── geometry ───────────────────────────────────────────────────────── */

    private float panelX() {
        return screen.windowX() + AetherMenuScreen.RAIL_W + PADDING;
    }

    private float panelY() {
        return screen.windowY() + AetherMenuScreen.HEADER_H + 4.0F;
    }

    private float panelW() {
        return screen.windowW() - AetherMenuScreen.RAIL_W - PADDING * 2.0F;
    }

    private int rowsToShow() {
        return Math.min(VISIBLE_ROWS, Math.max(1, palette.size()));
    }

    private float panelH() {
        return 30.0F + rowsToShow() * ROW_HEIGHT + 6.0F;
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    void draw(double mx, double my) {
        if (!open) {
            return;
        }
        float x = panelX();
        float y = panelY();
        float w = panelW();
        float h = Math.min(MAX_HEIGHT, panelH());

        UiCanvas.softShadow(x, y, w, h, 8.0F, UiTheme.withAlpha(0x000000, 150), 6);
        UiCanvas.roundRect(x, y, w, h, 8.0F, UiTheme.withAlpha(UiTheme.sheet(), 252));
        UiCanvas.outline(x, y, w, h, 8.0F, UiTheme.withAlpha(UiTheme.accent(), 90), 1.0F);

        // Search line
        AetherFont.drawIcon(UiIcon.SEARCH, 10.0F, x + 10.0F, y + 9.0F, UiTheme.textSoft());
        String query = palette.query();
        float textX = x + 26.0F;
        if (query.isEmpty()) {
            AetherFont.draw(10.0F, dev.aether.forge189.font.AetherFontManager.Face.MEDIUM,
                "Search modules, settings, keybinds and pages", textX, y + 8.0F, UiTheme.textFaint());
        } else {
            AetherFont.draw(10.0F, dev.aether.forge189.font.AetherFontManager.Face.MEDIUM,
                AetherFont.trim(10.0F, query, w - 44.0F), textX, y + 8.0F, UiTheme.text());
        }
        // Caret: a 1px rule that blinks on the wall clock, so it reads as a field without an animation.
        if ((System.currentTimeMillis() / 500L) % 2L == 0L) {
            float caretX = textX + (query.isEmpty() ? 0.0F : AetherFont.width(10.0F, query)) + 1.0F;
            UiCanvas.roundRect(caretX, y + 7.0F, 1.0F, 11.0F, 0.5F, UiTheme.accent());
        }
        AetherFont.drawRight(7.0F, dev.aether.forge189.font.AetherFontManager.Face.MEDIUM,
            "Ctrl+K", x + w - 8.0F, y + 9.0F, UiTheme.textFaint());
        UiCanvas.roundRect(x + 8.0F, y + 26.0F, w - 16.0F, 1.0F, 0.5F, UiTheme.edge());

        List<CommandPalette.Entry> results = palette.results();
        if (results.isEmpty()) {
            AetherFont.draw(9.0F, "No matches", x + 26.0F, y + 36.0F, UiTheme.textFaint());
            return;
        }

        int selected = palette.selectedIndex();
        if (selected < scrollOffset) {
            scrollOffset = selected;
        } else if (selected >= scrollOffset + VISIBLE_ROWS) {
            scrollOffset = selected - VISIBLE_ROWS + 1;
        }
        int last = Math.min(results.size(), scrollOffset + VISIBLE_ROWS);
        float rowY = y + 32.0F;
        for (int i = scrollOffset; i < last; i++) {
            CommandPalette.Entry entry = results.get(i);
            boolean active = i == selected;
            boolean hot = !active && mx >= x + 6.0F && mx < x + w - 6.0F
                && my >= rowY && my < rowY + ROW_HEIGHT - 2.0F;
            if (active) {
                UiCanvas.gradientRoundRect(x + 6.0F, rowY, w - 12.0F, ROW_HEIGHT - 2.0F, 5.0F,
                    UiTheme.withAlpha(UiTheme.accent(), 220), UiTheme.withAlpha(UiTheme.accentDeep(), 220));
            } else if (hot) {
                UiCanvas.roundRect(x + 6.0F, rowY, w - 12.0F, ROW_HEIGHT - 2.0F, 5.0F, UiTheme.cardHover());
            }
            int labelColour = active ? UiTheme.readableOn(UiTheme.accent())
                : hot ? UiTheme.text() : UiTheme.textSoft();
            int subColour = active ? UiTheme.readableOn(UiTheme.accent()) : UiTheme.textFaint();
            AetherFont.draw(9.5F, dev.aether.forge189.font.AetherFontManager.Face.MEDIUM,
                AetherFont.trim(9.5F, entry.label(), w - 120.0F), x + 14.0F,
                rowY + (ROW_HEIGHT - 2.0F - AetherFont.height(9.5F)) / 2.0F, labelColour);
            AetherFont.drawRight(7.5F, dev.aether.forge189.font.AetherFontManager.Face.REGULAR,
                AetherFont.trim(7.5F, entry.subtitle(), 90.0F), x + w - 12.0F,
                rowY + (ROW_HEIGHT - 2.0F - AetherFont.height(7.5F)) / 2.0F, subColour);
            rowY += ROW_HEIGHT;
        }
        if (results.size() > VISIBLE_ROWS) {
            AetherFont.drawRight(7.0F, dev.aether.forge189.font.AetherFontManager.Face.MEDIUM,
                "Enter to open  ·  Esc to close", x + w - 8.0F, y + h - 9.0F, UiTheme.textFaint());
        }
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    boolean key(char typedChar, int keyCode) {
        if (!open) {
            return false;
        }
        if (keyCode == 1) {
            close();
            return true;
        }
        if (keyCode == 28) { // Enter
            activate(palette.selection());
            return true;
        }
        if (keyCode == 200) { // Up
            palette.move(-1);
            return true;
        }
        if (keyCode == 208) { // Down
            palette.move(1);
            return true;
        }
        if (keyCode == 201) { // Page up
            palette.move(-VISIBLE_ROWS);
            return true;
        }
        if (keyCode == 209) { // Page down
            palette.move(VISIBLE_ROWS);
            return true;
        }
        if (keyCode == 14) { // Backspace
            String query = palette.query();
            if (!query.isEmpty()) {
                palette.query(query.substring(0, query.length() - 1));
            }
            scrollOffset = 0;
            return true;
        }
        if (typedChar >= 32 && typedChar < 127) {
            palette.query(palette.query() + typedChar);
            scrollOffset = 0;
            return true;
        }
        return true; // swallow everything else while the overlay owns the keyboard
    }

    boolean click(double mx, double my, int button) {
        if (!open || button != 0) {
            return open;
        }
        float x = panelX();
        float y = panelY();
        float w = panelW();
        List<CommandPalette.Entry> results = palette.results();
        float rowY = y + 32.0F;
        int last = Math.min(results.size(), scrollOffset + VISIBLE_ROWS);
        for (int i = scrollOffset; i < last; i++) {
            if (mx >= x + 6.0F && mx < x + w - 6.0F && my >= rowY && my < rowY + ROW_HEIGHT - 2.0F) {
                palette.select(i);
                activate(results.get(i));
                return true;
            }
            rowY += ROW_HEIGHT;
        }
        // A click outside the panel closes the overlay, like the reference's popovers.
        if (mx < x - 4.0F || mx > x + w + 4.0F || my < y - 4.0F || my > y + panelH() + 4.0F) {
            close();
        }
        return true;
    }

    void onWheel(int delta) {
        if (!open) {
            return;
        }
        palette.move(delta > 0 ? 1 : -1);
    }

    /* ── navigation ─────────────────────────────────────────────────────── */

    /**
     * Opens the place a result points at and closes the overlay.
     * <p>
     * A setting opens its module's settings scene rather than a page of its own: the module settings
     * grid is the only surface that holds the control, so "brightness" lands where brightness is.
     */
    private void activate(CommandPalette.Entry entry) {
        if (entry == null) {
            return;
        }
        close();
        if (entry.kind() == CommandPalette.Kind.PAGE && entry.page() != null) {
            screen.navigateTo(entry.page());
            return;
        }
        String moduleId = entry.moduleId();
        if (moduleId != null) {
            screen.openModuleSettings(moduleId);
            return;
        }
        if (entry.kind() == CommandPalette.Kind.KEYBIND && entry.propertyId() != null) {
            int split = entry.propertyId().lastIndexOf('.');
            if (split > 0) {
                screen.openModuleSettings(entry.propertyId().substring(0, split));
            }
        }
    }
}
