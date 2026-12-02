package dev.aether.menu.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import dev.aether.config.ConfigSchema;
import dev.aether.config.ModuleConfigIndex;
import dev.aether.config.property.Property;
import dev.aether.config.property.PropertyType;
import dev.aether.forge189.font.AetherFontManager;
import dev.aether.gui.AetherFont;
import dev.aether.menu.AetherMenuScreen;
import dev.aether.menu.MenuCategory;
import dev.aether.menu.comp.UiCombo;
import dev.aether.menu.comp.UiKeybindBox;
import dev.aether.menu.comp.UiSearchBox;
import dev.aether.menu.comp.UiSlider;
import dev.aether.menu.comp.UiTextBox;
import dev.aether.menu.comp.UiToggle;
import dev.aether.module.ClientModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleState;
import dev.aether.ui.ModuleSearch;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiMotion;
import dev.aether.ui.UiTheme;

/**
 * The module browser, rebuilt around the typed configuration model.
 * <p>
 * The page is a mod browser in the OneConfig sense rather than a list of rows: filter chips for the
 * client's real categories plus enabled/disabled/starred states, a sort switch, and a grid of module
 * cards that carry the enable switch, the favourite star and a way into the module's own settings.
 * Opening a card shows that module's typed options from {@link ModuleConfigIndex} - sectioned,
 * dependency-gated, with a per-option reset marker, copy/paste and reset-all.
 * <p>
 * Everything is driven by metadata: the chip row comes from {@code userVisibleCategories()}, the
 * option rows from the module's {@link ConfigSchema} and the editor for each row from
 * {@link PropertyType}. There is no per-setting table in this class, so a module that adds a setting
 * gets a control automatically.
 */
public final class ModsCategory extends MenuCategory {

    private static final AetherFontManager.Face FACE = AetherFontManager.Face.MEDIUM;

    /** Chip rows: height, horizontal padding, spacing, and the two row tops. */
    private static final float CHIP_H = 18.0F;
    private static final float CHIP_PAD = 20.0F;
    private static final float CHIP_GAP = 5.0F;
    private static final float CHIP_TOP = 9.0F;
    private static final float STATE_TOP = CHIP_TOP + 24.0F;
    /** The sort switch is wider than a chip so it reads as an action, not another filter. */
    private static final float SORT_PAD = 12.0F;

    private static final float CARD_H = 78.0F;
    private static final float CARD_GAP = 8.0F;
    /** Below this content width the grid drops to a single column. */
    private static final float TWO_COLUMN_MIN_W = 300.0F;
    /** Distance from the content top to the first card row (both chip rows). */
    private static final float LIST_TOP = 64.0F;
    /** Height of the fade band that masks the list's top and bottom edges. */
    private static final float LIST_FADE = 6.0F;

    /** Detail rows: one option, one section header. */
    private static final float OPTION_H = 34.0F;
    private static final float SECTION_H = 21.0F;
    /** How long a confirmation line stays in the options header. */
    private static final long NOTICE_MS = 2200L;

    /** Field height, and the widths of the text and number editors. */
    private static final float FIELD_H = 16.0F;
    private static final float TEXT_W = 110.0F;
    private static final float NUMBER_W = 80.0F;
    /** Range slider track, and the gap the reset marker sits in. */
    private static final float SLIDER_W = 122.0F;
    private static final float SLIDER_GAP = 18.0F;

    private static final Comparator<ClientModule> BY_NAME = new Comparator<ClientModule>() {
        public int compare(ClientModule left, ClientModule right) {
            return left.metadata().name().compareToIgnoreCase(right.metadata().name());
        }
    };

    private static final Comparator<ClientModule> BY_ENABLED_THEN_NAME = new Comparator<ClientModule>() {
        public int compare(ClientModule left, ClientModule right) {
            boolean leftOn = left.state() == ModuleState.ENABLED;
            boolean rightOn = right.state() == ModuleState.ENABLED;
            if (leftOn != rightOn) {
                return leftOn ? -1 : 1;
            }
            return BY_NAME.compare(left, right);
        }
    };

    /** Which modules the browser shows. */
    private enum Filter {
        ALL("All states"),
        ENABLED("Enabled"),
        DISABLED("Disabled"),
        FAVORITES("Starred");

        private final String label;

        Filter(String label) {
            this.label = label;
        }

        boolean accepts(ClientModule module, boolean starred) {
            boolean enabled = module.state() == ModuleState.ENABLED;
            switch (this) {
                case ENABLED:
                    return enabled;
                case DISABLED:
                    return !enabled;
                case FAVORITES:
                    return starred;
                default:
                    return true;
            }
        }
    }

    /** The options page's header actions, laid out right to left in this order. */
    private enum Action {
        RESET(UiIcon.REFRESH),
        PASTE(UiIcon.ADD),
        COPY(UiIcon.FOLDER),
        STAR(UiIcon.STAR);

        private final char icon;

        Action(char icon) {
            this.icon = icon;
        }
    }

    /** How the grid is ordered; the query's relevance order wins while a search is active. */
    private enum Sort {
        NAME("A to Z", BY_NAME),
        ENABLED_FIRST("Enabled first", BY_ENABLED_THEN_NAME);

        private final String label;
        private final Comparator<ClientModule> order;

        Sort(String label, Comparator<ClientModule> order) {
            this.label = label;
            this.order = order;
        }
    }

    private final List<ClientModule> visible = new ArrayList<ClientModule>();
    private final ModuleSearch search = new ModuleSearch();
    private final UiSearchBox searchBox = new UiSearchBox(new Runnable() {
        public void run() {
            refresh();
        }
    });

    private ModuleCategory category;
    private Filter filter = Filter.ALL;
    private Sort sort = Sort.NAME;

    /** The module whose options are open, or null while the browser shows. */
    private String openModuleId;
    private float detailFade;

    /** Per-card enable fade, keyed by module id. */
    private final Map<String, Float> enableAnim = new HashMap<String, Float>();

    /** The settings clipboard (copy in one module, paste into another). */
    private static Map<String, String> clipboard;
    private static String clipboardModule;

    /** A short confirmation line drawn in the detail header ("Copied 12 options"). */
    private String notice;
    private long noticeUntil;

    // Detail-scene control state
    private String capturePropertyId;
    private String pickerPropertyId;
    private final UiToggle toggleControl = new UiToggle();
    private final Map<String, UiSlider> sliders = new HashMap<String, UiSlider>();
    private final Map<String, UiCombo> combos = new HashMap<String, UiCombo>();
    /** Every text-editing control on the options page, keyed by {@code module|property}. */
    private final Map<String, UiTextBox> textFields = new HashMap<String, UiTextBox>();
    private final Map<String, UiKeybindBox> keybinds = new HashMap<String, UiKeybindBox>();

    /** Text measurement is pure for the bundled atlases, so widths and trims are measured once. */
    private final Map<String, Float> widths = new HashMap<String, Float>();
    private final Map<String, String> trims = new HashMap<String, String>();
    private final Picker picker = new Picker();

    private float draggingX;
    private float draggingW;
    private UiSlider draggingSlider;

    public ModsCategory(AetherMenuScreen screen, dev.aether.AetherClient client) {
        super(screen, client);
        refresh();
    }

    /* ── model ──────────────────────────────────────────────────────────── */

    @Override
    public String title() {
        return "Modules";
    }

    @Override
    public boolean hasSearch() {
        return openModule() == null;
    }

    @Override
    public void onShow() {
        super.onShow();
        closeDetail();
        refresh();
    }

    @Override
    public void update() {
        super.update();
        searchBox.update();
        for (ClientModule module : visible) {
            String id = module.metadata().id();
            Float current = enableAnim.get(id);
            float target = module.state() == ModuleState.ENABLED ? 1.0F : 0.0F;
            float next = current == null ? target : current + (target - current) * 0.28F;
            enableAnim.put(id, Float.valueOf(next));
        }
        float target = openModuleId == null ? 0.0F : 1.0F;
        detailFade += (target - detailFade) * 0.35F;
        if (openModuleId == null && detailFade < 0.01F) {
            detailFade = 0.0F;
        }
        if (draggingSlider != null) {
            draggingSlider.drag(draggingX, draggingW, screen.mouseX(), screen.mouseDown());
        }
        if (notice != null && System.currentTimeMillis() > noticeUntil) {
            notice = null;
        }
    }

    private ClientModule openModule() {
        return openModuleId == null ? null : client.modules().get(openModuleId);
    }

    private ConfigSchema openSchema() {
        return openModuleId == null ? null : client.config().findSchema(openModuleId);
    }

    /** Width of {@code text} at {@code size}, measured once per label. */
    private float textWidth(float size, String text) {
        String key = size + "|" + text;
        Float cached = widths.get(key);
        if (cached == null) {
            cached = Float.valueOf(AetherFont.width(size, FACE, text));
            widths.put(key, cached);
        }
        return cached.floatValue();
    }

    /** {@code text} trimmed with an ellipsis to {@code maxWidth}, measured once per width. */
    private String trimmed(float size, String text, float maxWidth) {
        String key = size + "|" + Math.round(maxWidth) + "|" + text;
        String cached = trims.get(key);
        if (cached == null) {
            cached = AetherFont.trim(size, FACE, text, maxWidth);
            trims.put(key, cached);
        }
        return cached;
    }

    /** Recomputes the visible modules from the query, the category chip and the state filter. */
    private void refresh() {
        search.source(client.modules().userVisible());
        search.query(searchBox.text());
        search.category(category);
        List<ClientModule> results = new ArrayList<ClientModule>();
        for (ClientModule module : search.results()) {
            boolean starred = client.preferences().isFavorite(module.metadata().id());
            if (filter.accepts(module, starred)) {
                results.add(module);
            }
        }
        // A query keeps the ranking's order (relevance first); otherwise the sort applies.
        if (searchBox.text().trim().isEmpty()) {
            Collections.sort(results, sort.order);
        }
        visible.clear();
        visible.addAll(results);
        clampScroll();
    }

    /* ── geometry ───────────────────────────────────────────────────────── */

    private int columns() {
        return innerW() >= TWO_COLUMN_MIN_W ? 2 : 1;
    }

    private float cardW() {
        int columns = columns();
        return (innerW() - CARD_GAP * (columns - 1)) / columns;
    }

    /** The card at {@code index} in reading order; drawing and clicking both use this box. */
    private Rect cardRect(int index) {
        int columns = columns();
        float w = cardW();
        return new Rect(innerX() + (index % columns) * (w + CARD_GAP),
            contentY() + LIST_TOP - scroll + (index / columns) * (CARD_H + CARD_GAP), w, CARD_H);
    }

    private void updateListHeight() {
        int columns = Math.max(1, columns());
        int rows = (visible.size() + columns - 1) / columns;
        setContentHeight(LIST_TOP + rows * (CARD_H + CARD_GAP) + LIST_FADE);
    }

    /* ── drawing: the browser ───────────────────────────────────────────── */

    @Override
    public void draw(double mx, double my) {
        if (detailFade > 0.02F) {
            drawDetail(mx, my, detailFade);
        }
        if (openModuleId == null) {
            drawBrowser(mx, my);
        }
    }

    private void drawBrowser(double mx, double my) {
        updateListHeight();
        drawCategoryChips(mx, my);
        drawStateChips(mx, my);

        UiCanvas.scissor(contentX(), contentY() + LIST_TOP - LIST_FADE, contentW(), contentH() - LIST_TOP + LIST_FADE);
        try {
            for (int i = 0; i < visible.size(); i++) {
                Rect card = cardRect(i);
                if (card.y > contentY() + contentH() || card.y + card.h < contentY() + LIST_TOP - LIST_FADE) {
                    continue;
                }
                drawCard(visible.get(i), card, mx, my);
            }
        } finally {
            UiCanvas.clearScissor();
        }
        if (visible.isEmpty()) {
            drawEmptyState();
        }
        drawEdgeFades(LIST_TOP - LIST_FADE);
    }

    private List<Chip> categoryChips() {
        List<Chip> chips = new ArrayList<Chip>();
        float y = contentY() + CHIP_TOP - scroll;
        float x = innerX();
        float allW = chipWidth("All");
        chips.add(new Chip("All", new Rect(x, y, allW, CHIP_H), null, null));
        x += allW + CHIP_GAP;
        for (ModuleCategory item : client.modules().userVisibleCategories()) {
            String label = categoryLabel(item);
            float w = chipWidth(label);
            chips.add(new Chip(label, new Rect(x, y, w, CHIP_H), item, null));
            x += w + CHIP_GAP;
        }
        return chips;
    }

    private void drawCategoryChips(double mx, double my) {
        for (Chip chip : categoryChips()) {
            boolean active = chip.category == null ? category == null : category == chip.category;
            drawChip(chip.rect, chip.label, active, mx, my);
        }
    }

    private List<Chip> stateChips() {
        List<Chip> chips = new ArrayList<Chip>();
        float y = contentY() + STATE_TOP - scroll;
        float x = innerX();
        for (Filter value : Filter.values()) {
            String label = stateLabel(value);
            float w = chipWidth(label);
            chips.add(new Chip(label, new Rect(x, y, w, CHIP_H), null, value));
            x += w + CHIP_GAP;
        }
        return chips;
    }

    private String stateLabel(Filter value) {
        return value == Filter.FAVORITES
            ? value.label + " " + client.preferences().favorites().size() : value.label;
    }

    /** The sort switch at the right end of the state row. */
    private Rect sortRect() {
        float w = chipWidth(sort.label) + SORT_PAD;
        return new Rect(innerX() + innerW() - w, contentY() + STATE_TOP - scroll, w, CHIP_H);
    }

    private void drawStateChips(double mx, double my) {
        for (Chip chip : stateChips()) {
            drawChip(chip.rect, chip.label, filter == chip.filter, mx, my);
        }
        Rect sortSwitch = sortRect();
        boolean hot = sortSwitch.contains(mx, my);
        UiCanvas.roundRect(sortSwitch.x, sortSwitch.y, sortSwitch.w, sortSwitch.h, 6.0F,
            UiTheme.withAlpha(UiTheme.card(), hot ? 255 : 210));
        String label = sort.label;
        AetherFont.draw(8.0F, FACE, label, sortSwitch.x + (sortSwitch.w - textWidth(8.0F, label)) / 2.0F,
            sortSwitch.y + (CHIP_H - AetherFont.height(8.0F)) / 2.0F,
            hot ? UiTheme.textSoft() : UiTheme.textFaint());
    }

    private float chipWidth(String label) {
        return textWidth(8.5F, label) + CHIP_PAD;
    }

    private void drawChip(Rect rect, String label, boolean active, double mx, double my) {
        boolean hot = !active && rect.contains(mx, my);
        if (active) {
            UiCanvas.gradientRoundRect(rect.x, rect.y, rect.w, rect.h, 6.0F,
                UiTheme.withAlpha(UiTheme.accent(), 240), UiTheme.withAlpha(UiTheme.accentDeep(), 240));
        } else {
            UiCanvas.roundRect(rect.x, rect.y, rect.w, rect.h, 6.0F,
                UiTheme.withAlpha(UiTheme.card(), hot ? 255 : 215));
        }
        AetherFont.draw(8.5F, FACE, label, rect.x + (rect.w - textWidth(8.5F, label)) / 2.0F,
            rect.y + (rect.h - AetherFont.height(8.5F)) / 2.0F,
            active ? UiTheme.readableOn(UiTheme.accent()) : hot ? UiTheme.text() : UiTheme.textSoft());
    }

    private void drawCard(ClientModule module, Rect card, double mx, double my) {
        boolean enabled = module.state() == ModuleState.ENABLED;
        Float animValue = enableAnim.get(module.metadata().id());
        float on = animValue == null ? (enabled ? 1.0F : 0.0F) : animValue.floatValue();
        boolean hot = card.contains(mx, my);

        UiCanvas.roundRect(card.x, card.y, card.w, card.h, 9.0F,
            hot ? UiTheme.cardHover() : UiTheme.withAlpha(UiTheme.card(), 235));
        if (on > 0.02F) {
            UiCanvas.roundRect(card.x, card.y + 9.0F, 2.5F, card.h - 18.0F, 1.25F,
                UiTheme.withAlpha(UiTheme.accent(), Math.round(235 * on)));
        }

        // Icon tile: accent gradient when the module is on, flat otherwise.
        float tile = 30.0F;
        float tileX = card.x + 12.0F;
        float tileY = card.y + 12.0F;
        if (on > 0.02F) {
            UiCanvas.gradientRoundRect(tileX, tileY, tile, tile, 8.0F,
                UiTheme.withAlpha(UiTheme.accent(), Math.round(235 * on)),
                UiTheme.withAlpha(UiTheme.accentDeep(), Math.round(235 * on)));
        } else {
            UiCanvas.roundRect(tileX, tileY, tile, tile, 8.0F, UiTheme.withAlpha(UiTheme.cardHover(), 255));
        }
        String initial = module.metadata().name().substring(0, 1).toUpperCase(Locale.ENGLISH);
        AetherFont.drawCentered(11.0F, FACE, initial, tileX,
            tileY + (tile - AetherFont.height(11.0F)) / 2.0F, tile,
            on > 0.5F ? UiTheme.readableOn(UiTheme.accent()) : UiTheme.textSoft());

        float textX = tileX + tile + 10.0F;
        float textW = card.x + card.w - textX - 14.0F;
        AetherFont.draw(11.0F, FACE, trimmed(11.0F, module.metadata().name(), textW),
            textX, card.y + 11.0F, enabled ? UiTheme.text() : UiTheme.textSoft());
        String description = module.metadata().description();
        if (!description.isEmpty()) {
            AetherFont.draw(7.5F, trimmed(7.5F, description, textW),
                textX, card.y + 25.0F, UiTheme.textFaint());
        }

        // Footer: category then option count on the left, star on the right, so nothing collides
        // with the switch above.
        String category = categoryLabel(module.metadata().category()).toUpperCase(Locale.ENGLISH);
        AetherFont.draw(6.5F, category, textX, card.y + card.h - 18.0F,
            UiTheme.withAlpha(UiTheme.textFaint(), 220));
        int options = client.config().optionCount(module.metadata().id());
        if (options > 0) {
            String count = "· " + options + (options == 1 ? " option" : " options");
            AetherFont.draw(6.5F, count, textX + textWidth(6.5F, category) + 6.0F,
                card.y + card.h - 18.0F, UiTheme.withAlpha(UiTheme.textFaint(), 190));
        }

        // Switch and star, drawn from the same zones the click path tests.
        Rect switchZone = switchRect(card);
        toggleControl.update(enabled);
        toggleControl.draw(switchZone.x + 2.0F, card.y + 11.0F, 0.78F, enabled, switchZone.contains(mx, my));

        boolean starred = client.preferences().isFavorite(module.metadata().id());
        Rect starZone = starRect(card);
        AetherFont.drawIcon(UiIcon.STAR, 10.0F, starZone.x + 8.0F, card.y + card.h - 19.0F,
            starred ? UiTheme.accent() : starZone.contains(mx, my) ? UiTheme.textSoft()
                : UiTheme.withAlpha(UiTheme.textFaint(), 170));
    }

    private void drawEmptyState() {
        String line = filter == Filter.FAVORITES
            ? "No starred modules yet - press the star on a card."
            : "No modules match this filter.";
        AetherFont.drawCentered(9.0F, line, innerX(), contentY() + LIST_TOP + 26.0F, innerW(),
            UiTheme.textFaint());
    }

    private void drawEdgeFades(float topOffset) {
        float fx = contentX();
        float fw = contentW();
        int sheet = UiTheme.sheet();
        for (int i = 0; i < 6; i++) {
            int alpha = Math.round(255 * (1.0F - (i + 0.5F) / 6.0F));
            int band = UiTheme.withAlpha(sheet, alpha);
            UiCanvas.roundRect(fx, contentY() + topOffset + i * 2.0F, fw, 2.0F, 0.0F, band);
            UiCanvas.roundRect(fx, contentY() + contentH() - (i + 1) * 2.0F, fw, 2.0F, 0.0F, band);
        }
    }

    /* ── drawing: the module's options ──────────────────────────────────── */

    private void drawDetail(double mx, double my, float fade) {
        ClientModule module = openModule();
        ConfigSchema schema = openSchema();
        if (module == null || schema == null) {
            closeDetail();
            return;
        }
        float px = innerX();
        float py = contentY() + 6.0F;
        float pw = innerW();
        float ph = contentH() - 12.0F;

        UiCanvas.roundRect(px, py, pw, ph, 10.0F, UiTheme.withAlpha(UiTheme.sheet(), Math.round(248 * fade)));

        // Header.
        Rect back = new Rect(px + 8.0F, py + 8.0F, 18.0F, 18.0F);
        AetherFont.drawIcon(UiIcon.CHEVRON_LEFT, 12.0F, px + 10.0F, py + 10.0F,
            back.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
        AetherFont.draw(11.0F, FACE, trimmed(11.0F, module.metadata().name(), pw - 150.0F),
            px + 28.0F, py + 7.0F, UiTheme.text());
        String description = module.metadata().description();
        if (!description.isEmpty()) {
            AetherFont.draw(7.0F, trimmed(7.0F, description, pw - 150.0F),
                px + 28.0F, py + 21.0F, UiTheme.textFaint());
        }

        // Actions, right to left: reset all, paste, copy, star.
        boolean canPaste = clipboard != null && !clipboard.isEmpty();
        drawAction(Action.RESET, px, py, pw, false, mx, my);
        drawAction(Action.PASTE, px, py, pw, canPaste, mx, my);
        drawAction(Action.COPY, px, py, pw, false, mx, my);
        drawAction(Action.STAR, px, py, pw, client.preferences().isFavorite(module.metadata().id()), mx, my);

        if (notice != null) {
            AetherFont.drawRight(7.0F, FACE, notice, actionRect(px, py, pw, Action.STAR).x - 8.0F,
                py + 13.0F, UiTheme.textFaint());
        }

        // Options: laid out once, then drawn from those boxes.
        float top = py + 38.0F;
        float bodyH = ph - 44.0F;
        OptionsLayout layout = layoutOptions(schema, px, pw);
        setContentHeight(layout.height);

        UiCanvas.scissor(px + 1.0F, top, pw - 2.0F, bodyH);
        try {
            for (OptionRow row : layout.rows) {
                if (row.section != null) {
                    if (row.row.y > top - SECTION_H && row.row.y < top + bodyH) {
                        AetherFont.draw(7.0F, FACE, row.section.toUpperCase(Locale.ENGLISH),
                            row.headerRule.x, row.row.y + 4.0F, UiTheme.textFaint());
                        UiCanvas.roundRect(row.headerRule.x, row.headerRule.y, row.headerRule.w,
                            row.headerRule.h, 0.0F, UiTheme.withAlpha(UiTheme.edge(), 140));
                    }
                    continue;
                }
                if (row.row.y + OPTION_H > top && row.row.y < top + bodyH) {
                    drawOption(schema, row, px, pw, mx, my);
                }
            }
        } finally {
            UiCanvas.clearScissor();
        }
        if (layout.rows.isEmpty()) {
            AetherFont.drawCentered(9.0F, "This module has no options.", px, top + 24.0F, pw,
                UiTheme.textFaint());
        }
    }

    private void drawAction(Action action, float px, float py, float pw, boolean active,
                            double mx, double my) {
        Rect rect = actionRect(px, py, pw, action);
        AetherFont.drawIcon(action.icon, 11.0F, rect.x, rect.y + 4.0F,
            active ? UiTheme.accent() : rect.contains(mx, my) ? UiTheme.text() : UiTheme.textSoft());
    }

    private void drawOption(ConfigSchema schema, OptionRow row, float px, float pw, double mx, double my) {
        Property property = row.property;
        if (row.row.contains(mx, my)) {
            UiCanvas.roundRect(row.row.x, row.row.y, row.row.w, row.row.h, 6.0F,
                UiTheme.withAlpha(UiTheme.card(), 200));
        }
        if (row.marker != null) {
            UiCanvas.circle(px + 8.0F, row.row.y + 11.0F, 2.0F, UiTheme.accent());
        }
        AetherFont.draw(9.0F, FACE, trimmed(9.0F, property.label(), pw - 200.0F),
            px + 15.0F, row.row.y + 5.0F, UiTheme.text());
        if (!property.description().isEmpty()) {
            AetherFont.draw(6.8F, trimmed(6.8F, property.description(), pw - 200.0F),
                px + 15.0F, row.row.y + 18.0F, UiTheme.textFaint());
        }
        if (row.marker != null) {
            AetherFont.drawIcon(UiIcon.REFRESH, 9.0F, row.marker.x + 3.0F, row.marker.y + 1.0F,
                row.marker.contains(mx, my) ? UiTheme.text() : UiTheme.textFaint());
        }
        drawControl(schema, property, row.control, mx, my);
    }

    private void drawControl(ConfigSchema schema, Property property, Rect control, double mx, double my) {
        String moduleId = schema.id();
        String key = moduleId + "|" + property.id();
        switch (property.type()) {
            case BOOLEAN: {
                boolean on = Boolean.TRUE.equals(property.value());
                toggleControl.update(on);
                toggleControl.draw(control.x, control.y, 0.8F, on, control.contains(mx, my));
                break;
            }
            case INTEGER:
            case RANGE:
            case NUMBER_FIELD: {
                if (property.isBounded()) {
                    UiSlider slider = sliderFor(moduleId, key, property);
                    slider.draw(control.x, control.y, control.w, mx, my);
                    if (slider.dragging()) {
                        draggingSlider = slider;
                        draggingX = control.x;
                        draggingW = control.w;
                    }
                } else {
                    numberFor(moduleId, key, property).draw(control.x, control.y, mx, my);
                }
                break;
            }
            case TEXT: {
                textFor(moduleId, key, property).draw(control.x, control.y, mx, my);
                break;
            }
            case CHOICE: {
                comboFor(moduleId, key, property).draw(control.x, control.y, mx, my);
                break;
            }
            case KEYBIND: {
                boolean capturing = property.id().equals(capturePropertyId);
                keybindFor(moduleId, key, property).draw(control.x, control.y, capturing, mx, my);
                break;
            }
            case COLOR: {
                int color = intValue(property.value(), 0xFFFFFFFF);
                boolean open = property.id().equals(pickerPropertyId);
                boolean hot = control.contains(mx, my);
                UiCanvas.roundRect(control.x, control.y, control.w, control.h, 4.0F, color);
                UiCanvas.outline(control.x, control.y, control.w, control.h, 4.0F,
                    open ? UiTheme.withAlpha(UiTheme.accent(), 220)
                        : hot ? UiTheme.textSoft() : UiTheme.edge(), 1.0F);
                if (open) {
                    drawPicker(control, property, mx, my);
                }
                break;
            }
            default: {
                // Kinds without a dedicated editor (lists, file paths) name their editor instead of
                // pretending to edit the value.
                AetherFont.drawRight(7.5F, FACE, property.type().control(), control.x + control.w,
                    control.y, UiTheme.textFaint());
                break;
            }
        }
    }

    /* ── the colour picker ──────────────────────────────────────────────── */

    /** The colour popover box, anchored under its swatch. */
    private static Rect pickerBox(Rect swatch) {
        return new Rect(swatch.x - 46.0F, swatch.y + 24.0F, 100.0F, 100.0F);
    }

    private void drawPicker(Rect swatch, Property property, double mx, double my) {
        Rect box = pickerBox(swatch);
        Rect strip = Picker.hueStrip(box);
        int color = intValue(property.value(), 0xFFFFFFFF);
        float hue = hueOf(color);
        int hueColor = java.awt.Color.HSBtoRGB(hue, 1.0F, 1.0F) | 0xFF000000;

        UiCanvas.roundRect(box.x - 8.0F, box.y - 8.0F, box.w + 28.0F, box.h + 16.0F, 8.0F,
            UiTheme.withAlpha(0x101116, 250));
        UiCanvas.scissor(box.x, box.y, box.w, box.h);
        UiCanvas.gradientRoundRect(box.x, box.y, box.w, box.h, 0.0F, hueColor, 0xFFFFFFFF);
        UiCanvas.gradientRoundRect(box.x, box.y, box.w, box.h, 0.0F, 0x00000000, 0xFF000000);
        UiCanvas.clearScissor();

        int[] stops = {0xFFFF0000, 0xFFFFFF00, 0xFF00FF00, 0xFF00FFFF, 0xFF0000FF, 0xFFFF00FF, 0xFFFF0000};
        float bandH = box.h / 6.0F;
        for (int i = 0; i < 6; i++) {
            UiCanvas.gradientRoundRect(strip.x, box.y + i * bandH, strip.w, bandH + 0.5F, 0.0F,
                stops[i], stops[i + 1]);
        }
        float[] hsv = new float[3];
        java.awt.Color.RGBtoHSB((color >> 16) & 0xFF, (color >> 8) & 0xFF, color & 0xFF, hsv);
        float markerX = box.x + hsv[1] * box.w;
        float markerY = box.y + (1.0F - hsv[2]) * box.h;
        UiCanvas.circle(markerX, markerY, 3.0F, 0xFFFFFFFF);
        UiCanvas.circle(markerX, markerY, 2.0F, color);
        UiCanvas.roundRect(strip.x - 2.0F, box.y + hue * box.h - 1.5F, strip.w + 4.0F, 3.0F, 1.5F,
            0xFFFFFFFF);

        picker.update(box, property, hue, mx, my);
    }

    private static final class Picker {
        private boolean pickingSv;
        private boolean pickingHue;
        private float hue = 1.0F;
        private Property bound;

        /** The saturation/value square: the whole box. */
        static Rect svArea(Rect box) {
            return box;
        }

        /** The hue strip to the right of the square. */
        static Rect hueStrip(Rect box) {
            return new Rect(box.x + box.w + 6.0F, box.y, 12.0F, box.h);
        }

        void update(Rect box, Property property, float currentHue, double mx, double my) {
            this.bound = property;
            this.hue = currentHue;
            if (!org.lwjgl.input.Mouse.isButtonDown(0)) {
                pickingSv = false;
                pickingHue = false;
                return;
            }
            if (pickingSv && svArea(box).contains(mx, my)) {
                float s = (float) ((mx - box.x) / box.w);
                float v = (float) (1.0D - (my - box.y) / box.h);
                int picked = java.awt.Color.HSBtoRGB(hue, Math.max(0.02F, s), Math.max(0.02F, v));
                bound.set(Integer.valueOf(picked | 0xFF000000));
            } else if (pickingHue && hueStrip(box).contains(mx, my)) {
                this.hue = (float) ((my - box.y) / box.h);
                int current = intValue(bound.value(), 0xFFFFFFFF);
                float[] hsv = new float[3];
                java.awt.Color.RGBtoHSB((current >> 16) & 0xFF, (current >> 8) & 0xFF, current & 0xFF, hsv);
                int picked = java.awt.Color.HSBtoRGB(hue, Math.max(0.15F, hsv[1]), Math.max(0.15F, hsv[2]));
                bound.set(Integer.valueOf(picked | 0xFF000000));
            }
        }

        boolean click(Rect box, double mx, double my) {
            if (svArea(box).contains(mx, my)) {
                pickingSv = true;
                return true;
            }
            if (hueStrip(box).contains(mx, my)) {
                pickingHue = true;
                return true;
            }
            return false;
        }
    }

    /* ── layout: one pass, consumed by drawing and by input ─────────────── */

    /** A rectangle in menu units. */
    private static final class Rect {
        final float x;
        final float y;
        final float w;
        final float h;

        Rect(float x, float y, float w, float h) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
        }

        boolean contains(double mx, double my) {
            return inside(mx, my, this.x, this.y, this.w, this.h);
        }
    }

    /** One chip in either chip row, with the destination it selects. */
    private static final class Chip {
        final String label;
        final Rect rect;
        final ModuleCategory category;
        final Filter filter;

        Chip(String label, Rect rect, ModuleCategory category, Filter filter) {
            this.label = label;
            this.rect = rect;
            this.category = category;
            this.filter = filter;
        }
    }

    /** One laid-out option row: a section header when {@code section} is set, otherwise an editor. */
    private static final class OptionRow {
        final Property property;
        final String section;
        final Rect row;
        final Rect headerRule;
        final Rect marker;
        final Rect control;

        OptionRow(Property property, String section, Rect row, Rect headerRule, Rect marker, Rect control) {
            this.property = property;
            this.section = section;
            this.row = row;
            this.headerRule = headerRule;
            this.marker = marker;
            this.control = control;
        }
    }

    /** A module's whole options page, laid out once per frame. */
    private static final class OptionsLayout {
        final List<OptionRow> rows;
        final float height;

        OptionsLayout(List<OptionRow> rows, float height) {
            this.rows = rows;
            this.height = height;
        }
    }

    /** The enable switch zone on a card. */
    private static Rect switchRect(Rect card) {
        return new Rect(card.x + card.w - 46.0F, card.y + 7.0F, 44.0F, 22.0F);
    }

    /** The favourite star zone on a card. */
    private static Rect starRect(Rect card) {
        return new Rect(card.x + card.w - 32.0F, card.y + card.h - 27.0F, 20.0F, 20.0F);
    }

    /** Header action button, right to left in {@link Action} order. */
    private static Rect actionRect(float px, float py, float pw, Action action) {
        return new Rect(px + pw - 30.0F - action.ordinal() * 24.0F, py + 7.0F, 18.0F, 18.0F);
    }

    /**
     * Lays a module's options out once: section headers, row boxes, reset markers and editor boxes.
     * Drawing and clicking both iterate the result, so a geometry change cannot move a control
     * without moving its hit zone.
     */
    private OptionsLayout layoutOptions(ConfigSchema schema, float px, float pw) {
        float right = px + pw - 14.0F;
        float top = contentY() + 6.0F + 38.0F - scroll;
        List<OptionRow> rows = new ArrayList<OptionRow>();
        float y = top;
        String section = null;
        for (Property property : schema.ordered()) {
            if (!property.section().isEmpty() && !property.section().equals(section)) {
                section = property.section();
                rows.add(new OptionRow(property, section,
                    new Rect(px + 10.0F, y, pw - 20.0F, SECTION_H),
                    new Rect(px + 14.0F, y + 15.0F, pw - 28.0F, 1.0F),
                    null, null));
                y += SECTION_H;
            }
            Rect control = controlRect(property, right, y);
            Rect marker = property.isDefault() ? null : new Rect(control.x - 20.0F, y + 7.0F, 15.0F, 15.0F);
            rows.add(new OptionRow(property, null,
                new Rect(px + 10.0F, y, pw - 20.0F, OPTION_H - 2.0F), null, marker, control));
            y += OPTION_H;
        }
        return new OptionsLayout(rows, y - top + 8.0F);
    }

    /** The editor box for one property, right-anchored at {@code right}. */
    private static Rect controlRect(Property property, float right, float ry) {
        switch (property.type()) {
            case BOOLEAN:
                return new Rect(right - 34.0F, ry + 9.0F, 34.0F, FIELD_H);
            case TEXT:
                return new Rect(right - TEXT_W, ry + 8.0F, TEXT_W, FIELD_H);
            case CHOICE:
                return new Rect(right - UiCombo.WIDTH, ry + 8.0F, UiCombo.WIDTH, FIELD_H);
            case KEYBIND:
                return new Rect(right - UiKeybindBox.WIDTH, ry + 8.0F, UiKeybindBox.WIDTH, FIELD_H);
            case COLOR:
                return new Rect(right - 18.0F, ry + 9.0F, 18.0F, FIELD_H);
            case INTEGER:
            case RANGE:
            case NUMBER_FIELD:
                return property.isBounded()
                    ? new Rect(right - SLIDER_W - SLIDER_GAP, ry + 20.0F, SLIDER_W, 4.0F)
                    : new Rect(right - NUMBER_W, ry + 8.0F, NUMBER_W, FIELD_H);
            default:
                // No editor: the row names the kind of control the property wants instead.
                return new Rect(right - 60.0F, ry + 11.0F, 60.0F, 10.0F);
        }
    }

    /* ── controls (one live instance per option) ────────────────────────── */

    private UiSlider sliderFor(final String moduleId, String key, final Property property) {
        UiSlider slider = sliders.get(key);
        if (slider == null) {
            slider = new UiSlider(property.min(), property.max(), property.step(), "",
                new UiSlider.Read() {
                    public double read() {
                        return numberValue(property.value());
                    }
                },
                new UiSlider.Write() {
                    public void write(double value) {
                        applyValue(moduleId, property, numeric(property, value));
                    }
                });
            sliders.put(key, slider);
        }
        return slider;
    }

    private UiCombo comboFor(final String moduleId, String key, final Property property) {
        UiCombo combo = combos.get(key);
        if (combo == null) {
            final List<String> choices = new ArrayList<String>(property.options());
            combo = new UiCombo(choices, new UiCombo.IntReader() {
                public int read() {
                    return choices.indexOf(String.valueOf(property.value()));
                }
            }, new UiCombo.IntWriter() {
                public void write(int index) {
                    if (index >= 0 && index < choices.size()) {
                        applyValue(moduleId, property, choices.get(index));
                    }
                }
            });
            combos.put(key, combo);
        }
        return combo;
    }

    private UiTextBox textFor(final String moduleId, String key, final Property property) {
        final UiTextBox[] holder = new UiTextBox[1];
        UiTextBox box = textFields.get(key);
        if (box == null) {
            box = new UiTextBox(TEXT_W, FIELD_H, "", new Runnable() {
                public void run() {
                    applyValue(moduleId, property, holder[0].text());
                }
            });
            holder[0] = box;
            box.setText(String.valueOf(property.value()));
            textFields.put(key, box);
        }
        return box;
    }

    private UiTextBox numberFor(final String moduleId, String key, final Property property) {
        final UiTextBox[] holder = new UiTextBox[1];
        UiTextBox box = textFields.get(key);
        if (box == null) {
            box = new UiTextBox(NUMBER_W, FIELD_H, "", new Runnable() {
                public void run() {
                    try {
                        double value = Double.parseDouble(holder[0].text().trim());
                        applyValue(moduleId, property, numeric(property, value));
                    } catch (NumberFormatException ignored) {
                        holder[0].setText(String.valueOf(property.value()));
                    }
                }
            });
            holder[0] = box;
            box.setText(String.valueOf(property.value()));
            textFields.put(key, box);
        }
        return box;
    }

    private UiKeybindBox keybindFor(final String moduleId, String key, final Property property) {
        UiKeybindBox box = keybinds.get(key);
        if (box == null) {
            box = new UiKeybindBox(new UiKeybindBox.KeyReader() {
                public int keyCode() {
                    return intValue(property.value(), 0);
                }
            }, new Runnable() {
                public void run() {
                    capturePropertyId = property.id();
                    client.input().capturingKey(true);
                }
            });
            keybinds.put(key, box);
        }
        return box;
    }

    private void applyValue(String moduleId, Property property, Object value) {
        try {
            if (client.config().set(moduleId, property.id(), value)) {
                saveQuietly();
            }
        } catch (IllegalArgumentException rejected) {
            showNotice(rejected.getMessage());
        }
    }

    private void showNotice(String message) {
        this.notice = message;
        this.noticeUntil = System.currentTimeMillis() + NOTICE_MS;
    }

    private void saveQuietly() {
        try {
            client.save();
        } catch (Exception ignored) {
        }
    }

    private void endCapture() {
        if (capturePropertyId != null) {
            capturePropertyId = null;
            client.input().capturingKey(false);
        }
    }

    private void closeDetail() {
        endCapture();
        openModuleId = null;
        detailFade = 0.0F;
        resetOptionState();
    }

    /* ── header extras ──────────────────────────────────────────────────── */

    @Override
    public void drawHeaderExtras(double mx, double my) {
        if (hasSearch()) {
            searchBox.draw(contentX() + contentW() - 175.0F, windowY() + 6.5F, mx, my);
        }
    }

    @Override
    public boolean clickHeaderExtras(double mx, double my, int button) {
        if (!hasSearch()) {
            return false;
        }
        return searchBox.click(contentX() + contentW() - 175.0F, windowY() + 6.5F, mx, my, button);
    }

    @Override
    public boolean keyHeaderExtras(char typedChar, int keyCode) {
        return hasSearch() && searchBox.key(typedChar, keyCode);
    }

    @Override
    public boolean capturesKeyboard() {
        if (searchBox.focused() || capturePropertyId != null) {
            return true;
        }
        for (UiTextBox box : textFields.values()) {
            if (box.focused()) {
                return true;
            }
        }
        return false;
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    public boolean click(double mx, double my, int button) {
        if (openModuleId != null && detailFade > 0.5F) {
            return clickDetail(mx, my, button);
        }
        return clickBrowser(mx, my, button);
    }

    private boolean clickBrowser(double mx, double my, int button) {
        if (button != 0) {
            return true;
        }
        for (Chip chip : categoryChips()) {
            if (chip.rect.contains(mx, my)) {
                category = chip.category;
                refresh();
                return true;
            }
        }
        for (Chip chip : stateChips()) {
            if (chip.rect.contains(mx, my)) {
                filter = chip.filter;
                refresh();
                return true;
            }
        }
        if (sortRect().contains(mx, my)) {
            sort = sort == Sort.NAME ? Sort.ENABLED_FIRST : Sort.NAME;
            refresh();
            return true;
        }
        for (int i = 0; i < visible.size(); i++) {
            Rect card = cardRect(i);
            if (!card.contains(mx, my)) {
                continue;
            }
            ClientModule module = visible.get(i);
            if (switchRect(card).contains(mx, my)) {
                client.modules().setEnabled(module.metadata().id(),
                    module.state() != ModuleState.ENABLED);
                client.config().pull(module.metadata().id());
                saveQuietly();
                return true;
            }
            if (starRect(card).contains(mx, my)) {
                client.preferences().toggleFavorite(module.metadata().id());
                saveQuietly();
                refresh();
                return true;
            }
            openModule(module.metadata().id());
            return true;
        }
        return true;
    }

    private void runAction(Action action, ClientModule module) {
        String moduleId = module.metadata().id();
        switch (action) {
            case RESET: {
                int reset = client.config().resetModule(moduleId);
                saveQuietly();
                showNotice(reset == 0 ? "Nothing to reset" : "Reset " + reset + " options");
                break;
            }
            case PASTE: {
                int applied = client.config().pasteModule(moduleId, clipboard);
                saveQuietly();
                showNotice(clipboard == null ? "Clipboard empty" : "Pasted " + applied + " options");
                break;
            }
            case COPY:
                clipboard = client.config().copyModule(moduleId);
                clipboardModule = module.metadata().name();
                showNotice("Copied " + clipboard.size() + " options from " + clipboardModule);
                break;
            case STAR:
                client.preferences().toggleFavorite(moduleId);
                saveQuietly();
                break;
            default:
                break;
        }
    }

    /** Clears everything the options page owns; entries from a previous module are never reused. */
    private void resetOptionState() {
        scroll = 0.0F;
        scrollTarget = 0.0F;
        pickerPropertyId = null;
        sliders.clear();
        combos.clear();
        textFields.clear();
        keybinds.clear();
    }

    private void openModule(String moduleId) {
        endCapture();
        openModuleId = moduleId;
        detailFade = 0.0F;
        resetOptionState();
        searchBox.setFocused(false);
        client.config().pull(moduleId);
    }

    private boolean clickDetail(double mx, double my, int button) {
        ClientModule module = openModule();
        ConfigSchema schema = openSchema();
        if (module == null || schema == null) {
            closeDetail();
            return true;
        }
        float px = innerX();
        float py = contentY() + 6.0F;
        float pw = innerW();
        float ph = contentH() - 12.0F;

        if (button == 0 && new Rect(px + 8.0F, py + 8.0F, 18.0F, 18.0F).contains(mx, my)) {
            stepBack();
            return true;
        }
        // Header actions.
        if (button == 0) {
            for (Action action : Action.values()) {
                if (actionRect(px, py, pw, action).contains(mx, my)) {
                    runAction(action, module);
                    return true;
                }
            }
        }

        OptionsLayout layout = layoutOptions(schema, px, pw);

        // The colour popover covers the options while open.
        if (pickerPropertyId != null) {
            for (OptionRow row : layout.rows) {
                if (row.section != null || !row.property.id().equals(pickerPropertyId)) {
                    continue;
                }
                if (picker.click(pickerBox(row.control), mx, my)) {
                    saveQuietly();
                    return true;
                }
                if (button == 0) {
                    pickerPropertyId = null;
                    saveQuietly();
                    return true;
                }
            }
        }

        String moduleId = module.metadata().id();
        for (OptionRow row : layout.rows) {
            if (row.section != null || row.row.y + OPTION_H < py + 38.0F || row.row.y > py + ph) {
                continue;
            }
            Property property = row.property;
            if (button == 0 && row.marker != null && row.marker.contains(mx, my)) {
                client.config().reset(moduleId, property.id());
                client.config().pull(moduleId);
                saveQuietly();
                return true;
            }
            String key = moduleId + "|" + property.id();
            switch (property.type()) {
                case BOOLEAN:
                    if (button == 0 && row.control.contains(mx, my)) {
                        applyValue(moduleId, property, Boolean.valueOf(!Boolean.TRUE.equals(property.value())));
                        return true;
                    }
                    break;
                case INTEGER:
                case RANGE:
                case NUMBER_FIELD:
                    if (property.isBounded()) {
                        UiSlider slider = sliderFor(moduleId, key, property);
                        if (slider.click(row.control.x, row.control.y, row.control.w, mx, my, button)) {
                            draggingSlider = slider;
                            draggingX = row.control.x;
                            draggingW = row.control.w;
                            return true;
                        }
                    } else if (numberFor(moduleId, key, property)
                        .click(row.control.x, row.control.y, mx, my, button)) {
                        return true;
                    }
                    break;
                case TEXT:
                    if (textFor(moduleId, key, property).click(row.control.x, row.control.y, mx, my, button)) {
                        return true;
                    }
                    break;
                case CHOICE:
                    if (comboFor(moduleId, key, property).click(row.control.x, row.control.y, mx, my, button)) {
                        saveQuietly();
                        return true;
                    }
                    break;
                case KEYBIND:
                    if (keybindFor(moduleId, key, property).click(row.control.x, row.control.y, mx, my, button)) {
                        return true;
                    }
                    break;
                case COLOR:
                    if (button == 0 && row.control.contains(mx, my)) {
                        pickerPropertyId = property.id().equals(pickerPropertyId) ? null : property.id();
                        return true;
                    }
                    break;
                default:
                    break;
            }
        }
        for (UiTextBox box : textFields.values()) {
            box.clickOutside();
        }
        return true;
    }

    @Override
    public void release(double mx, double my, int button) {
        if (draggingSlider != null) {
            draggingSlider.drag(draggingX, draggingW, mx, false);
            draggingSlider = null;
            saveQuietly();
        }
        if (pickerPropertyId != null) {
            saveQuietly();
        }
    }

    @Override
    public boolean key(char typedChar, int keyCode) {
        if (capturePropertyId != null) {
            ConfigSchema schema = openSchema();
            if (keyCode != 1 && schema != null) {
                Property property = schema.find(capturePropertyId);
                if (property != null) {
                    applyValue(schema.id(), property, Integer.valueOf(keyCode));
                }
            }
            endCapture();
            return true;
        }
        if (openModuleId != null) {
            for (UiTextBox box : textFields.values()) {
                if (box.key(typedChar, keyCode)) {
                    return true;
                }
            }
            return false;
        }
        // Typing on the browser refocuses the search field, like the reference.
        if (!searchBox.focused() && typedChar >= 32 && typedChar < 127) {
            searchBox.setFocused(true);
        }
        return false;
    }

    @Override
    public boolean stepBack() {
        if (capturePropertyId != null) {
            endCapture();
            return true;
        }
        if (pickerPropertyId != null) {
            pickerPropertyId = null;
            saveQuietly();
            return true;
        }
        if (openModuleId != null) {
            closeDetail();
            refresh();
            return true;
        }
        if (searchBox.focused()) {
            searchBox.setFocused(false);
            return true;
        }
        return false;
    }

    /* ── helpers ────────────────────────────────────────────────────────── */

    private static boolean inside(double mx, double my, float x, float y, float w, float h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private static int intValue(Object value, int fallback) {
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    private static double numberValue(Object value) {
        return value instanceof Number ? ((Number) value).doubleValue() : 0.0D;
    }

    /** Writes a number in the property's own storage type, so a float setting stays a float. */
    private static Object numeric(Property property, double value) {
        switch (property.type()) {
            case INTEGER:
            case LONG:
                return Integer.valueOf((int) Math.round(value));
            default:
                return Double.valueOf(value);
        }
    }

    private static float hueOf(int argb) {
        float[] hsv = new float[3];
        java.awt.Color.RGBtoHSB((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, hsv);
        return hsv[0];
    }

    private static String categoryLabel(ModuleCategory category) {
        switch (category) {
            case GENERAL: return "General";
            case PERFORMANCE: return "Performance";
            case GRAPHICS: return "Graphics";
            case RENDER: return "Render";
            case INTERFACE: return "Interface";
            case MOVEMENT: return "Movement";
            case AUDIO: return "Audio";
            case HUD: return "HUD";
            case PVP: return "PvP";
            case COSMETICS: return "Cosmetics";
            case ACCESSIBILITY: return "Accessibility";
            case THEMES: return "Themes";
            default: return category.name();
        }
    }

    /* ── entry points ───────────────────────────────────────────────────── */

    /**
     * Opens one module's options by id - the destination the Ctrl+K palette uses.
     *
     * @return true when the module exists, false when the id is unknown
     */
    public boolean openSettings(String moduleId) {
        ClientModule module = client.modules().get(moduleId);
        if (module == null || !module.metadata().userFacing()) {
            refresh();
            return false;
        }
        openModule(moduleId);
        return true;
    }

    /* ── headless test / visual-debug hooks ─────────────────────────────── */

    /** Preselects a module category chip (the theme selector's entry point). */
    public void focusCategory(ModuleCategory category) {
        this.category = category;
        refresh();
    }

    public void debugSearch(String query) {
        searchBox.setText(query);
        refresh();
    }

    public void debugSelectCategory(String label) {
        List<ModuleCategory> categories = client.modules().userVisibleCategories();
        for (int i = 0; i < categories.size(); i++) {
            if (categoryLabel(categories.get(i)).equalsIgnoreCase(label)) {
                category = categories.get(i);
                refresh();
                return;
            }
        }
        if ("All".equalsIgnoreCase(label)) {
            category = null;
            refresh();
        }
    }

    public void debugToggleFirst() {
        if (!visible.isEmpty()) {
            ClientModule module = visible.get(0);
            client.modules().setEnabled(module.metadata().id(), module.state() != ModuleState.ENABLED);
            client.config().pull(module.metadata().id());
            saveQuietly();
        }
    }

    /** Stars the first card and shows the Starred filter - the screenshot walker's star state. */
    public void debugStarFirst() {
        if (!visible.isEmpty()) {
            String id = visible.get(0).metadata().id();
            if (!client.preferences().isFavorite(id)) {
                client.preferences().toggleFavorite(id);
            }
            filter = Filter.FAVORITES;
            saveQuietly();
            refresh();
        }
    }

    /** Drops the Starred filter so the walker can open a card's options afterwards. */
    public void debugShowAll() {
        filter = Filter.ALL;
        refresh();
    }

    public void debugOpenFirstSettings() {
        if (!visible.isEmpty()) {
            openModule(visible.get(0).metadata().id());
        }
    }

    public void debugBack() {
        stepBack();
    }

    @Override
    public void dispose() {
        endCapture();
    }
}
