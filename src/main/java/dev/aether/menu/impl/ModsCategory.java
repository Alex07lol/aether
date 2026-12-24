package dev.aether.menu.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import dev.aether.AetherClient;
import dev.aether.animation.FrameClock;
import dev.aether.config.ConfigSchema;
import dev.aether.config.property.Property;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.UiText;
import dev.aether.menu.AetherMenuScreen;
import dev.aether.menu.MenuCategory;
import dev.aether.menu.comp.Flash;
import dev.aether.menu.comp.ModulePreviewRenderer;
import dev.aether.menu.comp.OptionPanel;
import dev.aether.menu.comp.UiSearchBox;
import dev.aether.menu.comp.UiToggle;
import dev.aether.module.ClientModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleState;
import dev.aether.ui.ModuleSearch;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiTheme;

/**
 * The redesigned module browser:
 * <ul>
 *   <li>Contextual header with page title, subtitle, search input, module count and sort selector.</li>
 *   <li>Responsive 1–4 column grid with visible-area culling, smooth scrolling and clean cards.</li>
 *   <li>Module cards with meaningful outline icon, top-right toggle, title, description and
 *       bottom-right settings gear (hidden when the module has no options).</li>
 *   <li>Contextual right-side Module Settings Panel (docked when wide, overlay when compact)
 *       with live previews and schema-driven {@link OptionPanel} controls.</li>
 * </ul>
 */
public final class ModsCategory extends MenuCategory {

    private static final Face FACE_MEDIUM = Face.MEDIUM;
    private static final Face FACE_SEMIBOLD = Face.SEMIBOLD;

    /** Content header geometry. */
    private static final float HEADER_TOP = 10.0F;
    private static final float HEADER_AREA_H = 56.0F;

    /** Card geometry & spacing. */
    private static final float MIN_CARD_W = 148.0F;
    private static final float CARD_H = 98.0F;
    private static final float CARD_GAP = 10.0F;
    private static final float CARD_RADIUS = 8.0F;
    private static final float CARD_PAD = 11.0F;

    /** Right-side contextual settings panel. */
    private static final float PANEL_W = 248.0F;
    private static final float PANEL_GAP = 12.0F;
    private static final float DOCK_MIN_INNER_W = 600.0F;
    private static final float PANEL_PAD = 12.0F;
    private static final float PANEL_HEADER_H = 54.0F;
    private static final float PANEL_ACTION_H = 22.0F;

    private static final long NOTICE_MS = 2200L;

    private enum Filter {
        ALL("All"),
        ENABLED("Enabled"),
        DISABLED("Disabled"),
        FAVORITES("Starred");

        final String label;

        Filter(String label) {
            this.label = label;
        }

        boolean accepts(ClientModule module, boolean starred) {
            boolean enabled = module.state() == ModuleState.ENABLED;
            switch (this) {
                case ENABLED: return enabled;
                case DISABLED: return !enabled;
                case FAVORITES: return starred;
                default: return true;
            }
        }
    }

    private enum Sort {
        NAME_ASC("Sort: A-Z"),
        NAME_DESC("Sort: Z-A"),
        ENABLED_FIRST("Sort: Enabled"),
        DISABLED_FIRST("Sort: Disabled"),
        RECENT("Sort: Recent");

        final String label;

        Sort(String label) {
            this.label = label;
        }

        Sort next() {
            Sort[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private final List<ClientModule> visible = new ArrayList<ClientModule>();
    private final ModuleSearch search = new ModuleSearch();
    private final UiSearchBox searchBox = new UiSearchBox(new Runnable() {
        public void run() {
            refresh();
        }
    }, "Search modules...");

    private ModuleCategory category;
    private Filter filter = Filter.ALL;
    private Sort sort = Sort.NAME_ASC;

    /** Per-card animation state: hover 0..1 and toggle 0..1. */
    private final Map<String, Float> toggleAnim = new HashMap<String, Float>();
    private final Map<String, Float> hoverAnim = new HashMap<String, Float>();
    private final UiToggle toggleControl = new UiToggle();

    /** Right-side contextual settings panel state. */
    private String openModuleId;
    private float panelAnim;
    private float panelScroll;
    private float panelScrollTarget;
    private float panelMaxScroll;

    /** Tooltip hover tracking for truncated descriptions. */
    private String tooltipText;
    private float tooltipX;
    private float tooltipY;
    private String hoveredDescId;
    private long hoveredDescSince;

    /** Settings clipboard & confirmation flash. */
    private static Map<String, String> clipboard;
    private final Flash flash = new Flash(NOTICE_MS);

    private final OptionPanel panel = new OptionPanel(new OptionPanel.Binding() {
        public void write(Property property, Object value) {
            if (openModuleId != null) {
                client.config().set(openModuleId, property.id(), value);
                client.preferences().markModified(openModuleId);
            }
        }

        public void reset(Property property) {
            if (openModuleId != null) {
                client.config().reset(openModuleId, property.id());
                client.config().pull(openModuleId);
                client.preferences().markModified(openModuleId);
            }
        }

        public void save() {
            saveQuietly();
        }

        public void notice(String message) {
            flash.show(message);
        }

        public void beginKeyCapture() {
            client.input().capturingKey(true);
        }

        public void endKeyCapture() {
            client.input().capturingKey(false);
        }
    }, "This module has no configurable options.");

    public ModsCategory(AetherMenuScreen screen, AetherClient client) {
        super(screen, client);
        refresh();
    }

    @Override
    public String title() {
        return category == null ? "Modules" : category.label();
    }

    public ModuleCategory selectedCategory() {
        return category;
    }

    @Override
    public boolean hasSearch() {
        return true;
    }

    @Override
    public String footerStatus() {
        int enabled = 0;
        for (ClientModule m : client.modules().userVisible()) {
            if (m.state() == ModuleState.ENABLED) {
                enabled++;
            }
        }
        return visible.size() + " modules shown · " + enabled + " enabled";
    }

    @Override
    public void onShow() {
        super.onShow();
        refresh();
    }

    @Override
    public void update() {
        super.update();
        searchBox.update();
        boolean animate = client.preferences().uiAnimations();
        float dt = FrameClock.deltaMillis();
        float toggleStep = animate ? Math.min(1.0F, 1.0F - (float) Math.exp(-dt / 42.0F)) : 1.0F;
        float hoverStep = animate ? Math.min(1.0F, 1.0F - (float) Math.exp(-dt / 36.0F)) : 1.0F;

        for (ClientModule module : visible) {
            String id = module.metadata().id();
            float target = module.state() == ModuleState.ENABLED ? 1.0F : 0.0F;
            Float cur = toggleAnim.get(id);
            float next = cur == null ? target : cur + (target - cur) * toggleStep;
            if (Math.abs(target - next) < 0.005F) next = target;
            toggleAnim.put(id, Float.valueOf(next));

            float hTarget = id.equals(hoveredDescId) ? 1.0F : 0.0F;
            Float hCur = hoverAnim.get(id);
            float hNext = hCur == null ? hTarget : hCur + (hTarget - hCur) * hoverStep;
            if (Math.abs(hTarget - hNext) < 0.005F) hNext = hTarget;
            hoverAnim.put(id, Float.valueOf(hNext));
        }

        float pTarget = openModuleId == null ? 0.0F : 1.0F;
        if (!animate) {
            panelAnim = pTarget;
        } else {
            panelAnim += (pTarget - panelAnim) * Math.min(1.0F, 1.0F - (float) Math.exp(-dt / 55.0F));
            if (Math.abs(pTarget - panelAnim) < 0.005F) panelAnim = pTarget;
        }

        if (!animate) {
            panelScroll = panelScrollTarget;
        } else {
            panelScroll += (panelScrollTarget - panelScroll) * Math.min(1.0F, 1.0F - (float) Math.exp(-dt / 60.0F));
        }
        panelScrollTarget = Math.max(0.0F, Math.min(panelMaxScroll, panelScrollTarget));
        panelScroll = Math.max(0.0F, Math.min(panelMaxScroll, panelScroll));

        panel.update(screen.mouseX(), screen.mouseDown());
    }

    private ClientModule openModule() {
        return openModuleId == null ? null : client.modules().get(openModuleId);
    }

    private ConfigSchema openSchema() {
        return openModuleId == null ? null : client.config().findSchema(openModuleId);
    }

    private boolean isDocked() {
        return innerW() >= DOCK_MIN_INNER_W;
    }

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
        if (searchBox.text().trim().isEmpty()) {
            Collections.sort(results, comparatorFor(sort));
        }
        visible.clear();
        visible.addAll(results);
        clampScroll();
    }

    private Comparator<ClientModule> comparatorFor(final Sort mode) {
        return new Comparator<ClientModule>() {
            public int compare(ClientModule a, ClientModule b) {
                switch (mode) {
                    case NAME_DESC:
                        return b.metadata().name().compareToIgnoreCase(a.metadata().name());
                    case ENABLED_FIRST: {
                        boolean ea = a.state() == ModuleState.ENABLED;
                        boolean eb = b.state() == ModuleState.ENABLED;
                        if (ea != eb) return ea ? -1 : 1;
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                    }
                    case DISABLED_FIRST: {
                        boolean ea = a.state() == ModuleState.ENABLED;
                        boolean eb = b.state() == ModuleState.ENABLED;
                        if (ea != eb) return ea ? 1 : -1;
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                    }
                    case RECENT: {
                        long ta = client.preferences().lastModified(a.metadata().id());
                        long tb = client.preferences().lastModified(b.metadata().id());
                        if (ta != tb) return tb > ta ? 1 : -1;
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                    }
                    case NAME_ASC:
                    default:
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                }
            }
        };
    }

    /* ── layout geometry ────────────────────────────────────────────────── */

    private float gridWidth() {
        if (openModuleId != null && isDocked()) {
            return Math.max(160.0F, innerW() - PANEL_W - PANEL_GAP);
        }
        return innerW();
    }

    private int columns() {
        float w = gridWidth();
        return Math.max(1, Math.min(4, (int) ((w + CARD_GAP) / (MIN_CARD_W + CARD_GAP))));
    }

    private float cardWidth() {
        int cols = columns();
        return (gridWidth() - CARD_GAP * (cols - 1)) / cols;
    }

    private float listTopY() {
        return contentY() + HEADER_AREA_H;
    }

    private float listHeight() {
        return Math.max(40.0F, contentH() - HEADER_AREA_H);
    }

    private Rect cardRect(int index) {
        int cols = columns();
        float w = cardWidth();
        float x = innerX() + (index % cols) * (w + CARD_GAP);
        float y = listTopY() - scroll + (index / cols) * (CARD_H + CARD_GAP);
        return new Rect(x, y, w, CARD_H);
    }

    private void updateGridHeight() {
        int cols = columns();
        int rows = (visible.size() + cols - 1) / cols;
        float total = HEADER_AREA_H + rows * (CARD_H + CARD_GAP) + 8.0F;
        setContentHeight(total);
    }

    private Rect searchRect() {
        float sw = Math.min(180.0F, Math.max(110.0F, innerW() * 0.32F));
        searchBox.setWidth(sw);
        return new Rect(innerX() + innerW() - sw, contentY() + HEADER_TOP, sw, UiSearchBox.HEIGHT);
    }

    private Rect sortRect() {
        float w = Math.max(76.0F, AetherFont.width(8.0F, FACE_MEDIUM, sort.label) + 18.0F);
        return new Rect(innerX() + innerW() - w, contentY() + 36.0F, w, 16.0F);
    }

    private Rect filterRect() {
        Rect sr = sortRect();
        String label = "Filter: " + filter.label;
        float w = Math.max(58.0F, AetherFont.width(8.0F, FACE_MEDIUM, label) + 16.0F);
        return new Rect(sr.x - w - 6.0F, sr.y, w, 16.0F);
    }

    /* ── drawing ────────────────────────────────────────────────────────── */

    @Override
    public void draw(double mx, double my) {
        updateGridHeight();
        tooltipText = null;

        boolean overlayBlocked = openModuleId != null && !isDocked() && panelAnim > 0.05F;
        double gridMx = overlayBlocked ? -10000.0 : mx;
        double gridMy = overlayBlocked ? -10000.0 : my;

        drawContentHeader(gridMx, gridMy);
        drawGrid(gridMx, gridMy);

        if (panelAnim > 0.01F && openModuleId != null) {
            drawSettingsPanel(mx, my);
        }
        if (tooltipText != null && client.preferences().showTooltips()) {
            drawTooltip(tooltipText, tooltipX, tooltipY);
        }
    }

    private void drawContentHeader(double mx, double my) {
        float x = innerX();
        float y = contentY() + HEADER_TOP;

        // Page title + subtitle
        String heading = category == null ? "Modules" : category.label();
        AetherFont.draw(15.0F, FACE_SEMIBOLD, heading, x, y - 1.0F, UiTheme.text());
        String sub = category == null ? "Customize your experience"
            : "Configure " + category.label().toLowerCase() + " modules";
        AetherFont.draw(8.5F, Face.REGULAR, sub, x, y + 17.0F, UiTheme.textSoft());

        // Search box
        Rect sr = searchRect();
        searchBox.draw(sr.x, sr.y, mx, my);

        // Sub-header row: count on left, filter + sort pills on right
        float subY = contentY() + 38.0F;
        String countLabel = (category == null ? "All modules" : category.label()) + " · " + visible.size();
        AetherFont.draw(8.5F, FACE_MEDIUM, countLabel, x, subY, UiTheme.textSoft());

        Rect sortBox = sortRect();
        boolean sortHot = sortBox.contains(mx, my);
        UiCanvas.roundRect(sortBox.x, sortBox.y, sortBox.w, sortBox.h, 4.0F,
            sortHot ? UiTheme.cardHover() : UiTheme.card());
        UiCanvas.outline(sortBox.x, sortBox.y, sortBox.w, sortBox.h, 4.0F, UiTheme.border(), 1.0F);
        AetherFont.drawCentered(8.0F, FACE_MEDIUM, sort.label, sortBox.x,
            sortBox.y + (sortBox.h - AetherFont.height(8.0F)) / 2.0F, sortBox.w,
            sortHot ? UiTheme.text() : UiTheme.textSoft());

        Rect filterBox = filterRect();
        boolean filterHot = filterBox.contains(mx, my);
        boolean filterActive = filter != Filter.ALL;
        UiCanvas.roundRect(filterBox.x, filterBox.y, filterBox.w, filterBox.h, 4.0F,
            filterHot ? UiTheme.cardHover() : UiTheme.card());
        UiCanvas.outline(filterBox.x, filterBox.y, filterBox.w, filterBox.h, 4.0F,
            filterActive ? UiTheme.withAlpha(UiTheme.accent(), 140) : UiTheme.border(), 1.0F);
        AetherFont.drawCentered(8.0F, FACE_MEDIUM, "Filter: " + filter.label, filterBox.x,
            filterBox.y + (filterBox.h - AetherFont.height(8.0F)) / 2.0F, filterBox.w,
            filterActive ? UiTheme.accent() : filterHot ? UiTheme.text() : UiTheme.textSoft());
    }

    private void drawGrid(double mx, double my) {
        float top = listTopY();
        float h = listHeight();
        float gw = gridWidth();

        UiCanvas.scissor(innerX() - 2.0F, top, gw + 8.0F, h);
        try {
            if (visible.isEmpty()) {
                String msg = searchBox.text().trim().isEmpty()
                    ? "No modules in this filter."
                    : "No modules match \"" + searchBox.text().trim() + "\".";
                AetherFont.drawCentered(9.5F, msg, innerX(), top + 36.0F, gw, UiTheme.textFaint());
            } else {
                String nextHoveredDesc = null;
                for (int i = 0; i < visible.size(); i++) {
                    Rect card = cardRect(i);
                    if (card.bottom() < top || card.y > top + h) {
                        continue; // visible-area culling
                    }
                    ClientModule module = visible.get(i);
                    if (drawCard(module, card, mx, my)) {
                        nextHoveredDesc = module.metadata().id();
                    }
                }
                if (nextHoveredDesc == null) {
                    hoveredDescId = null;
                    hoveredDescSince = 0L;
                } else if (!nextHoveredDesc.equals(hoveredDescId)) {
                    hoveredDescId = nextHoveredDesc;
                    hoveredDescSince = System.currentTimeMillis();
                }
            }
        } finally {
            UiCanvas.clearScissor();
        }

        // Scrollbar indicator when scrollable
        if (maxScroll > 1.0F) {
            float barX = innerX() + gw + 4.0F;
            float thumbH = Math.max(18.0F, h * (h / (h + maxScroll)));
            float thumbY = top + (h - thumbH) * (scroll / maxScroll);
            UiCanvas.roundRect(barX, thumbY, 2.5F, thumbH, 1.25F, UiTheme.withAlpha(UiTheme.textFaint(), 120));
        }
    }

    /** @return true if the card's truncated description is currently hovered. */
    private boolean drawCard(ClientModule module, Rect card, double mx, double my) {
        String id = module.metadata().id();
        boolean enabled = module.state() == ModuleState.ENABLED;
        boolean selected = id.equals(openModuleId);
        boolean hot = card.contains(mx, my);

        Float animObj = toggleAnim.get(id);
        float t = animObj == null ? (enabled ? 1.0F : 0.0F) : animObj.floatValue();

        int bg = hot ? UiTheme.cardHover() : UiTheme.card();
        int borderColor = selected
            ? UiTheme.accent()
            : enabled
                ? UiTheme.withAlpha(UiTheme.accent(), hot ? 140 : 95)
                : (hot ? UiTheme.blend(UiTheme.border(), UiTheme.text(), 0.12F) : UiTheme.border());

        UiCanvas.roundRect(card.x, card.y, card.w, card.h, CARD_RADIUS, bg);
        UiCanvas.outline(card.x, card.y, card.w, card.h, CARD_RADIUS, borderColor, 1.0F);

        // Top-left: meaningful outline icon
        char icon = UiIcon.forModule(id, module.metadata().category());
        int iconColor = enabled ? UiTheme.accent() : (hot ? UiTheme.textSoft() : UiTheme.textFaint());
        AetherFont.drawIcon(icon, 14.0F, card.x + CARD_PAD, card.y + CARD_PAD, iconColor);

        // Top-right: toggle switch
        Rect toggleBox = toggleRect(card);
        toggleControl.drawProgress(toggleBox.x, toggleBox.y, 0.85F, t, toggleBox.contains(mx, my));

        // Middle-left: module name
        float textW = card.w - CARD_PAD * 2.0F;
        String name = UiText.trim(10.5F, FACE_MEDIUM, module.metadata().name(), textW);
        AetherFont.draw(10.5F, FACE_MEDIUM, name, card.x + CARD_PAD, card.y + 38.0F,
            enabled ? UiTheme.text() : UiTheme.blend(UiTheme.text(), UiTheme.textSoft(), 0.25F));

        // Bottom-left: short description (clear of gear icon if present)
        int optionCount = client.config().optionCount(id);
        boolean hasSettings = optionCount > 0;
        float descMaxW = card.w - CARD_PAD * 2.0F - (hasSettings ? 20.0F : 0.0F);
        String fullDesc = module.metadata().description();
        String trimmedDesc = fullDesc == null || fullDesc.isEmpty() ? ""
            : UiText.trim(8.0F, Face.REGULAR, fullDesc, descMaxW);
        if (!trimmedDesc.isEmpty()) {
            AetherFont.draw(8.0F, Face.REGULAR, trimmedDesc, card.x + CARD_PAD, card.y + 56.0F,
                UiTheme.textSoft());
        }

        // Category label subtle footer
        AetherFont.draw(7.0F, Face.REGULAR, module.metadata().category().label(),
            card.x + CARD_PAD, card.y + card.h - 17.0F, UiTheme.textFaint());

        // Bottom-right: gear icon ONLY if module has settings
        if (hasSettings) {
            Rect gearBox = gearRect(card);
            boolean gearHot = gearBox.contains(mx, my);
            AetherFont.drawIcon(UiIcon.GEAR, 11.0F, gearBox.x + 2.0F, gearBox.y + 2.0F,
                gearHot ? UiTheme.accent() : (hot ? UiTheme.textSoft() : UiTheme.textFaint()));
        }

        // Tooltip if description was truncated and hovered
        boolean truncated = fullDesc != null && !trimmedDesc.equals(fullDesc);
        if (truncated && hot && !toggleBox.contains(mx, my)) {
            if (id.equals(hoveredDescId) && System.currentTimeMillis() - hoveredDescSince >= 100L) {
                tooltipText = fullDesc;
                tooltipX = (float) mx + 8.0F;
                tooltipY = (float) my + 12.0F;
            }
            return true;
        }
        return false;
    }

    /* ── contextual right-side settings panel ───────────────────────────── */

    private Rect panelRect() {
        float w = PANEL_W;
        float h = contentH() - 16.0F;
        float x = innerX() + innerW() - w * panelAnim + (1.0F - panelAnim) * 20.0F;
        float y = contentY() + 8.0F;
        return new Rect(x, y, w, h);
    }

    private void drawSettingsPanel(double mx, double my) {
        ClientModule module = openModule();
        ConfigSchema schema = openSchema();
        if (module == null || schema == null) {
            closePanel();
            return;
        }
        if (!isDocked()) {
            UiCanvas.roundRect(contentX(), contentY(), contentW(), contentH(), 0.0F,
                UiTheme.withAlpha(0x080A0E, Math.round(125 * panelAnim)));
        }

        Rect p = panelRect();
        UiCanvas.softShadow(p.x, p.y, p.w, p.h, 8.0F,
            UiTheme.withAlpha(0x000000, Math.round(90 * panelAnim)), 3);
        UiCanvas.roundRect(p.x, p.y, p.w, p.h, 8.0F,
            UiTheme.withAlpha(UiTheme.sidebar(), Math.round(252 * panelAnim)));
        UiCanvas.outline(p.x, p.y, p.w, p.h, 8.0F, UiTheme.border(), 1.0F);

        UiCanvas.scissor(p.x, p.y, p.w, p.h);
        try {
            // Header: close button, name, toggle
            Rect closeBox = panelCloseRect(p);
            boolean closeHot = closeBox.contains(mx, my);
            AetherFont.drawIcon(UiIcon.DISMISS, 10.0F, closeBox.x + 3.0F, closeBox.y + 3.0F,
                closeHot ? UiTheme.text() : UiTheme.textSoft());

            boolean enabled = module.state() == ModuleState.ENABLED;
            Rect toggleBox = panelToggleRect(p);
            Float animObj = toggleAnim.get(module.metadata().id());
            float t = animObj == null ? (enabled ? 1.0F : 0.0F) : animObj.floatValue();
            toggleControl.drawProgress(toggleBox.x, toggleBox.y, 0.85F, t, toggleBox.contains(mx, my));

            float titleX = closeBox.right() + 4.0F;
            float titleW = toggleBox.x - titleX - 8.0F;
            AetherFont.draw(11.5F, FACE_SEMIBOLD,
                UiText.trim(11.5F, FACE_SEMIBOLD, module.metadata().name(), titleW),
                titleX, p.y + 11.0F, UiTheme.text());

            String desc = module.metadata().description();
            if (desc != null && !desc.isEmpty()) {
                AetherFont.draw(8.0F, Face.REGULAR,
                    UiText.trim(8.0F, Face.REGULAR, desc, p.w - PANEL_PAD * 2.0F),
                    p.x + PANEL_PAD, p.y + 29.0F, UiTheme.textSoft());
            }

            // Action bar: Reset defaults, Star, Copy, Paste
            float actY = p.y + PANEL_HEADER_H - 12.0F;
            Rect resetBox = panelResetRect(p, actY);
            boolean resetHot = resetBox.contains(mx, my);
            UiCanvas.roundRect(resetBox.x, resetBox.y, resetBox.w, resetBox.h, 4.0F,
                resetHot ? UiTheme.cardHover() : UiTheme.card());
            UiCanvas.outline(resetBox.x, resetBox.y, resetBox.w, resetBox.h, 4.0F, UiTheme.border(), 1.0F);
            AetherFont.drawCentered(7.5F, FACE_MEDIUM, "Reset defaults", resetBox.x,
                resetBox.y + (resetBox.h - AetherFont.height(7.5F)) / 2.0F, resetBox.w,
                resetHot ? UiTheme.text() : UiTheme.textSoft());

            boolean starred = client.preferences().isFavorite(module.metadata().id());
            Rect starBox = panelActionRect(p, actY, 0);
            AetherFont.drawIcon(UiIcon.STAR, 10.0F, starBox.x + 3.0F, starBox.y + 3.0F,
                starred ? UiTheme.accent() : (starBox.contains(mx, my) ? UiTheme.text() : UiTheme.textFaint()));

            Rect copyBox = panelActionRect(p, actY, 1);
            AetherFont.drawIcon(UiIcon.FOLDER, 10.0F, copyBox.x + 3.0F, copyBox.y + 3.0F,
                copyBox.contains(mx, my) ? UiTheme.text() : UiTheme.textFaint());

            Rect pasteBox = panelActionRect(p, actY, 2);
            boolean canPaste = clipboard != null && !clipboard.isEmpty();
            AetherFont.drawIcon(UiIcon.ADD, 10.0F, pasteBox.x + 3.0F, pasteBox.y + 3.0F,
                canPaste ? (pasteBox.contains(mx, my) ? UiTheme.accent() : UiTheme.textSoft()) : UiTheme.textFaint());

            String notice = flash.message();
            if (notice != null) {
                AetherFont.draw(7.5F, FACE_MEDIUM, notice, resetBox.right() + 6.0F, actY + 4.0F, UiTheme.success());
            }

            float cursorY = actY + PANEL_ACTION_H + 8.0F;
            UiCanvas.roundRect(p.x + PANEL_PAD, cursorY - 4.0F, p.w - PANEL_PAD * 2.0F, 1.0F, 0.0F, UiTheme.border());

            // Live preview (when meaningful for this module)
            if (ModulePreviewRenderer.supports(module)) {
                ModulePreviewRenderer.draw(module, schema, p.x + PANEL_PAD, cursorY,
                    p.w - PANEL_PAD * 2.0F, ModulePreviewRenderer.PREVIEW_H);
                cursorY += ModulePreviewRenderer.PREVIEW_H + 8.0F;
            }

            // Schema-driven OptionPanel body
            float bodyH = Math.max(40.0F, p.bottom() - cursorY - 6.0F);
            OptionPanel.Layout layout = panel.layout(schema, p.x + 2.0F, cursorY - panelScroll, p.w - 4.0F);
            panelMaxScroll = Math.max(0.0F, layout.height - bodyH);
            UiCanvas.scissor(p.x + 2.0F, cursorY, p.w - 4.0F, bodyH);
            try {
                panel.draw(schema, layout, cursorY, bodyH, mx, my);
            } finally {
                UiCanvas.clearScissor();
            }
        } finally {
            UiCanvas.clearScissor();
        }
    }

    private void drawTooltip(String text, float x, float y) {
        float maxW = 190.0F;
        String shown = AetherFont.trim(8.0F, text, (int) maxW);
        float tw = AetherFont.width(8.0F, shown) + 14.0F;
        float th = 18.0F;
        float tx = Math.min(x, screen.windowX() + screen.windowW() - tw - 8.0F);
        float ty = Math.min(y, screen.windowY() + screen.windowH() - th - 8.0F);
        UiCanvas.roundRect(tx, ty, tw, th, 4.0F, UiTheme.sheet());
        UiCanvas.outline(tx, ty, tw, th, 4.0F, UiTheme.border(), 1.0F);
        AetherFont.draw(8.0F, shown, tx + 7.0F, ty + (th - AetherFont.height(8.0F)) / 2.0F, UiTheme.text());
    }

    /* ── hitboxes ───────────────────────────────────────────────────────── */

    private static Rect toggleRect(Rect card) {
        float tw = UiToggle.TRACK_W * 0.85F;
        float th = UiToggle.TRACK_H * 0.85F;
        return new Rect(card.x + card.w - CARD_PAD - tw, card.y + CARD_PAD, tw, th);
    }

    private static Rect gearRect(Rect card) {
        return new Rect(card.x + card.w - CARD_PAD - 15.0F, card.y + card.h - 21.0F, 15.0F, 15.0F);
    }

    private static Rect panelCloseRect(Rect p) {
        return new Rect(p.x + PANEL_PAD - 2.0F, p.y + 10.0F, 16.0F, 16.0F);
    }

    private static Rect panelToggleRect(Rect p) {
        float tw = UiToggle.TRACK_W * 0.85F;
        float th = UiToggle.TRACK_H * 0.85F;
        return new Rect(p.x + p.w - PANEL_PAD - tw, p.y + 11.0F, tw, th);
    }

    private static Rect panelResetRect(Rect p, float y) {
        return new Rect(p.x + PANEL_PAD, y, 76.0F, 17.0F);
    }

    private static Rect panelActionRect(Rect p, float y, int slotFromRight) {
        return new Rect(p.x + p.w - PANEL_PAD - 16.0F - slotFromRight * 20.0F, y, 16.0F, 16.0F);
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    public boolean clickHeaderExtras(double mx, double my, int button) {
        Rect sr = searchRect();
        if (searchBox.click(sr.x, sr.y, mx, my, button)) {
            return true;
        }
        return false;
    }

    @Override
    public boolean keyHeaderExtras(char typedChar, int keyCode) {
        return searchBox.key(typedChar, keyCode);
    }

    @Override
    public boolean capturesKeyboard() {
        return searchBox.focused() || panel.capturesKeyboard();
    }

    @Override
    public boolean click(double mx, double my, int button) {
        if (searchRect().contains(mx, my)) {
            return searchBox.click(searchRect().x, searchRect().y, mx, my, button);
        }
        searchBox.clickOutside(mx, my);

        if (openModuleId != null && panelAnim > 0.5F) {
            Rect p = panelRect();
            if (p.contains(mx, my)) {
                return clickPanel(p, mx, my, button);
            }
            if (!isDocked()) {
                closePanel();
                return true;
            }
        }

        if (button == 0) {
            if (sortRect().contains(mx, my)) {
                sort = sort.next();
                refresh();
                return true;
            }
            if (filterRect().contains(mx, my)) {
                Filter[] vals = Filter.values();
                filter = vals[(filter.ordinal() + 1) % vals.length];
                refresh();
                return true;
            }
        }

        float top = listTopY();
        float h = listHeight();
        if (my < top || my > top + h) {
            return true;
        }

        for (int i = 0; i < visible.size(); i++) {
            Rect card = cardRect(i);
            if (card.bottom() < top || card.y > top + h || !card.contains(mx, my)) {
                continue;
            }
            ClientModule module = visible.get(i);
            String id = module.metadata().id();
            if (button == 1) {
                openModule(id);
                return true;
            }
            if (button == 0) {
                if (toggleRect(card).contains(mx, my)) {
                    toggleModule(id);
                    return true;
                }
                if (client.config().optionCount(id) > 0) {
                    openModule(id);
                    return true;
                }
                toggleModule(id);
                return true;
            }
        }
        return true;
    }

    private boolean clickPanel(Rect p, double mx, double my, int button) {
        ClientModule module = openModule();
        ConfigSchema schema = openSchema();
        if (module == null || schema == null) {
            closePanel();
            return true;
        }
        String id = module.metadata().id();
        if (button == 0) {
            if (panelCloseRect(p).contains(mx, my)) {
                closePanel();
                return true;
            }
            if (panelToggleRect(p).contains(mx, my)) {
                toggleModule(id);
                return true;
            }
            float actY = p.y + PANEL_HEADER_H - 12.0F;
            if (panelResetRect(p, actY).contains(mx, my)) {
                int reset = client.config().resetModule(id);
                saveQuietly();
                flash.show(reset == 0 ? "Already default" : "Reset " + reset + " options");
                return true;
            }
            if (panelActionRect(p, actY, 0).contains(mx, my)) {
                client.preferences().toggleFavorite(id);
                saveQuietly();
                return true;
            }
            if (panelActionRect(p, actY, 1).contains(mx, my)) {
                clipboard = client.config().copyModule(id);
                flash.show("Copied " + clipboard.size() + " options");
                return true;
            }
            if (panelActionRect(p, actY, 2).contains(mx, my)) {
                int applied = client.config().pasteModule(id, clipboard);
                saveQuietly();
                flash.show(clipboard == null ? "Clipboard empty" : "Pasted " + applied + " options");
                return true;
            }
        }

        float cursorY = p.y + PANEL_HEADER_H - 12.0F + PANEL_ACTION_H + 8.0F;
        if (ModulePreviewRenderer.supports(module)) {
            cursorY += ModulePreviewRenderer.PREVIEW_H + 8.0F;
        }
        float bodyH = Math.max(40.0F, p.bottom() - cursorY - 6.0F);
        OptionPanel.Layout layout = panel.layout(schema, p.x + 2.0F, cursorY - panelScroll, p.w - 4.0F);
        panel.click(schema, layout, cursorY, bodyH, mx, my, button);
        return true;
    }

    @Override
    public void onWheel(double mx, double my, int delta) {
        if (openModuleId != null && panelAnim > 0.5F && panelRect().contains(mx, my)) {
            panelScrollTarget = Math.max(0.0F, Math.min(panelMaxScroll, panelScrollTarget - delta * 22.0F));
            return;
        }
        super.onWheel(mx, my, delta);
    }

    @Override
    public void release(double mx, double my, int button) {
        panel.release(mx);
    }

    @Override
    public boolean key(char typedChar, int keyCode) {
        ConfigSchema schema = openSchema();
        if (schema != null && panel.key(schema, typedChar, keyCode)) {
            return true;
        }
        if (!searchBox.focused() && typedChar >= 32 && typedChar < 127) {
            searchBox.setFocused(true);
            searchBox.key(typedChar, keyCode);
            return true;
        }
        return false;
    }

    @Override
    public boolean stepBack() {
        if (panel.stepBack()) {
            return true;
        }
        if (openModuleId != null) {
            closePanel();
            return true;
        }
        if (searchBox.focused()) {
            searchBox.setFocused(false);
            return true;
        }
        return false;
    }

    private void toggleModule(String id) {
        ClientModule m = client.modules().get(id);
        client.modules().setEnabled(id, m.state() != ModuleState.ENABLED);
        client.preferences().markModified(id);
        client.config().pull(id);
        saveQuietly();
    }

    private void openModule(String moduleId) {
        if (moduleId.equals(openModuleId)) {
            return;
        }
        openModuleId = moduleId;
        panelScroll = 0.0F;
        panelScrollTarget = 0.0F;
        panel.dispose();
        searchBox.setFocused(false);
        client.config().pull(moduleId);
    }

    private void closePanel() {
        openModuleId = null;
        panelScroll = 0.0F;
        panelScrollTarget = 0.0F;
        panel.dispose();
    }

    /* ── entry points & debug hooks ─────────────────────────────────────── */

    public boolean openSettings(String moduleId) {
        ClientModule module = client.modules().get(moduleId);
        if (module == null || !module.metadata().userFacing()) {
            refresh();
            return false;
        }
        openModule(moduleId);
        return true;
    }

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
            if (categories.get(i).label().equalsIgnoreCase(label)) {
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
            toggleModule(visible.get(0).metadata().id());
        }
    }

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
        panel.dispose();
    }
}
