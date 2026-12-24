package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.setting.Range;
import dev.aether.module.setting.Setting;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/**
 * Redesigned Aether module interface for Ornithe Fabric 1.8.9:
 * Graphite colour system (#101216 / #15171C / #1C1F26 / #6495ED),
 * workspace + dynamic category sidebar, responsive module grid with
 * outline icons and toggles, and a contextual right-side settings panel
 * with live previews. Rendered to a supersampled cached texture that
 * only redraws when state changes.
 */
public final class AetherModsScreen extends GuiScreen {

    /** Logical canvas dimensions (scaled to ~75% of screen). */
    private static final int W = 1040;
    private static final int H = 600;
    private static final int SS = 2;

    /** Centralized Graphite colour tokens. */
    private static final int C_BG = 0xF5101216;          // #101216 @ 96%
    private static final int C_SIDEBAR = 0xFF15171C;     // #15171C
    private static final int C_CARD = 0xFF1C1F26;        // #1C1F26
    private static final int C_CARD_HOVER = 0xFF252932;  // #252932
    private static final int C_BORDER = 0xFF2C3039;      // #2C3039
    private static final int C_TEXT = 0xFFF0F2F5;        // #F0F2F5
    private static final int C_TEXT_SEC = 0xFFB0BAC8; // #B0BAC8
    private static final int C_TEXT_MUTED = 0xFF929CAC; // #929CAC
    private static final int C_ACCENT = 0xFF6495ED;      // #6495ED
    private static final int C_TOGGLE_OFF = 0xFF383D46;  // #383D46
    private static final int C_ERROR = 0xFFEF6464;       // #EF6464

    /** Structural layout metrics. */
    private static final int TOP_H = 48;
    private static final int FOOTER_H = 34;
    private static final int SIDEBAR_W = 192;
    private static final int CONTENT_X = SIDEBAR_W + 24;
    private static final int CONTENT_R = W - 24;
    private static final int GRID_Y = TOP_H + 86;
    private static final int GRID_H = H - FOOTER_H - GRID_Y - 10;
    private static final int CARD_H = 108;
    private static final int CARD_GAP = 12;
    private static final int PANEL_W = 312;
    private static final int PANEL_GAP = 16;
    private static final int ROW_H = 48;

    private static final Font F_BRAND;
    private static final Font F_HEADING;
    private static final Font F_SUBHEAD;
    private static final Font F_CARD_TITLE;
    private static final Font F_BODY;
    private static final Font F_SMALL;
    private static final Font F_TINY;

    static {
        Font reg = loadFont("/assets/aether/fonts/Inter-Regular.ttf", 13F);
        Font med = loadFont("/assets/aether/fonts/Inter-Medium.ttf", 14F);
        Font semi = loadFont("/assets/aether/fonts/Inter-SemiBold.ttf", 14F);
        F_BRAND = semi.deriveFont(17F);
        F_HEADING = semi.deriveFont(22F);
        F_SUBHEAD = semi.deriveFont(12F);
        F_CARD_TITLE = med.deriveFont(14F);
        F_BODY = reg.deriveFont(13F);
        F_SMALL = reg.deriveFont(11.5F);
        F_TINY = med.deriveFont(10.5F);
    }

    private static Font loadFont(String path, float size) {
        try (InputStream in = AetherModsScreen.class.getResourceAsStream(path)) {
            if (in != null) {
                return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(size);
            }
        } catch (Exception ignored) {
        }
        return new Font("SansSerif", Font.PLAIN, Math.round(size));
    }

    private enum SortMode {
        NAME_ASC("Sort: A-Z"),
        NAME_DESC("Sort: Z-A"),
        ENABLED_FIRST("Sort: Enabled"),
        DISABLED_FIRST("Sort: Disabled");

        final String label;
        SortMode(String label) { this.label = label; }
        SortMode next() {
            SortMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private enum FilterMode {
        ALL("All"),
        ENABLED("Enabled"),
        DISABLED("Disabled");

        final String label;
        FilterMode(String label) { this.label = label; }
        FilterMode next() {
            FilterMode[] vals = values();
            return vals[(ordinal() + 1) % vals.length];
        }
    }

    private final GuiScreen parent;
    private final List<AbstractModule> available = new ArrayList<AbstractModule>();
    private final List<ModuleCategory> tabs = new ArrayList<ModuleCategory>();
    private ModuleCategory category;
    private SortMode sortMode = SortMode.NAME_ASC;
    private FilterMode filterMode = FilterMode.ALL;

    private AbstractModule selected;
    private Setting<?> editing;
    private Setting<?> dragging;
    private Setting<?> expanded;
    private boolean searchFocused;
    private boolean waitingForKey;
    private String search = "";
    private String editText = "";
    private int scroll;
    private int panelScroll;
    private int hoveredCard = -1;
    private int texture = -1;
    private int drawnState = Integer.MIN_VALUE;
    private float scale, left, top;

    public AetherModsScreen(GuiScreen parent) {
        this.parent = parent;
    }

    /** Opens directly on a module; also used by the isolated UI probe. */
    public AetherModsScreen(GuiScreen parent, AbstractModule module) {
        this.parent = parent;
        this.selected = module;
    }

    @Override
    public void initGui() {
        available.clear();
        available.addAll(AbstractModule.modules());
        tabs.clear();
        for (ModuleCategory value : ModuleCategory.values()) {
            for (AbstractModule module : available) {
                if (module.metadata().category() == value) {
                    tabs.add(value);
                    break;
                }
            }
        }
        dirty();
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        scale = Math.min(width * 0.76F / W, height * 0.76F / H);
        left = (width - W * scale) / 2F;
        top = (height - H * scale) / 2F;
        int px = (int) ((mouseX - left) / scale);
        int py = (int) ((mouseY - top) / scale);

        int hovered = cardAt(px, py);
        if (hovered != hoveredCard) {
            hoveredCard = hovered;
            dirty();
        }
        int state = stateHash();
        if (texture < 0 || state != drawnState) {
            drawImage();
            drawnState = state;
        }

        // Subtle world dim so gameplay remains visible behind the window
        Gui.drawRect(0, 0, width, height, mc.theWorld != null ? 0x6E080A0E : 0xEB080A0E);

        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glColor4f(1, 1, 1, 1);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        Gui.drawModalRectWithCustomSizedTexture(Math.round(left), Math.round(top), 0, 0,
            Math.round(W * scale), Math.round(H * scale), W * scale, H * scale);
    }

    private void drawImage() {
        BufferedImage image = new BufferedImage(W * SS, H * SS, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

        // Main window body (#101216 @ 96%, 12px radius)
        g.setColor(new Color(C_BG, true));
        g.fill(new RoundRectangle2D.Float(0, 0, W - 1, H - 1, 24, 24));

        // Sidebar background (#15171C)
        g.setClip(new RoundRectangle2D.Float(0, 0, W - 1, H - 1, 24, 24));
        g.setColor(new Color(C_SIDEBAR, true));
        g.fillRect(0, TOP_H, SIDEBAR_W, H - TOP_H);
        g.setClip(null);

        // Subtle 1px structural dividers (#2C3039)
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(0, TOP_H, W - 1, TOP_H);
        g.drawLine(SIDEBAR_W, TOP_H, SIDEBAR_W, H - FOOTER_H);
        g.drawLine(0, H - FOOTER_H, W - 1, H - FOOTER_H);
        g.draw(new RoundRectangle2D.Float(0.5F, 0.5F, W - 2, H - 2, 24, 24));

        drawTopBar(g);
        drawSidebar(g);
        drawHeader(g);
        drawGrid(g);
        if (selected != null) {
            drawSettingsPanel(g);
        }
        drawFooter(g);

        g.dispose();
        if (texture >= 0) TextureUtil.deleteTexture(texture);
        texture = GL11.glGenTextures();
        TextureUtil.uploadTextureImage(texture, image);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private void drawTopBar(Graphics2D g) {
        g.setColor(new Color(C_ACCENT, true));
        g.fillRoundRect(20, 17, 4, 14, 2, 2);
        text(g, "A E T H E R", 32, 30, F_BRAND, C_TEXT);

        // Close button
        g.setColor(new Color(C_CARD, true));
        g.fillRoundRect(W - 86, 11, 68, 26, 7, 7);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(W - 86, 11, 68, 26, 7, 7);
        textCentered(g, "Close", W - 52, 28, F_SMALL, C_TEXT_SEC);
    }

    private void drawSidebar(Graphics2D g) {
        int x = 14;
        int w = SIDEBAR_W - 28;
        int y = TOP_H + 22;

        text(g, "WORKSPACE", x + 8, y, F_TINY, C_TEXT_MUTED);
        y += 12;
        y = drawSidebarRow(g, x, y, w, "Modules", null, category == null && selected == null);
        y = drawSidebarRow(g, x, y, w, "Cosmetics", null, false);
        y = drawSidebarRow(g, x, y, w, "Video Settings", null, false);

        y += 10;
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(x + 4, y, x + w - 4, y);
        y += 22;

        text(g, "CATEGORIES", x + 8, y, F_TINY, C_TEXT_MUTED);
        y += 12;

        y = drawSidebarRow(g, x, y, w, "All modules", String.valueOf(available.size()), category == null);
        for (ModuleCategory cat : tabs) {
            int count = 0;
            for (AbstractModule m : available) {
                if (m.metadata().category() == cat) count++;
            }
            y = drawSidebarRow(g, x, y, w, label(cat), String.valueOf(count), category == cat);
        }
    }

    private int drawSidebarRow(Graphics2D g, int x, int y, int w, String name, String badge, boolean active) {
        int h = 28;
        if (active) {
            g.setColor(new Color(C_CARD_HOVER, true));
            g.fillRoundRect(x, y, w, h, 7, 7);
            g.setColor(new Color(C_ACCENT, true));
            g.fillRoundRect(x, y + 6, 3, h - 12, 2, 2);
        }
        text(g, name, x + 12, y + 19, F_BODY, active ? C_TEXT : C_TEXT_SEC);
        if (badge != null) {
            g.setFont(F_SMALL);
            int bw = g.getFontMetrics().stringWidth(badge);
            text(g, badge, x + w - 10 - bw, y + 18, F_SMALL, active ? C_TEXT_SEC : C_TEXT_MUTED);
        }
        return y + h + 4;
    }

    private void drawHeader(Graphics2D g) {
        String title = category == null ? "Modules" : label(category);
        text(g, title, CONTENT_X, TOP_H + 34, F_HEADING, C_TEXT);
        text(g, "Customize your experience", CONTENT_X, TOP_H + 54, F_SMALL, C_TEXT_SEC);

        // Search input
        int sx = CONTENT_R - 230;
        int sy = TOP_H + 16;
        g.setColor(new Color(searchFocused ? C_CARD_HOVER : C_CARD, true));
        g.fillRoundRect(sx, sy, 230, 30, 8, 8);
        g.setColor(new Color(searchFocused ? C_ACCENT : C_BORDER, true));
        g.drawRoundRect(sx, sy, 230, 30, 8, 8);
        text(g, search.isEmpty() ? "Search modules..." : fit(g, search, 185, F_BODY),
            sx + 12, sy + 20, F_BODY, search.isEmpty() ? C_TEXT_MUTED : C_TEXT);
        if (!search.isEmpty()) {
            text(g, "×", sx + 210, sy + 20, F_BODY, C_TEXT_SEC);
        }

        // Sub-header: count + filter + sort
        List<AbstractModule> list = visible();
        String countText = (category == null ? "All modules" : label(category)) + " · " + list.size();
        text(g, countText, CONTENT_X, TOP_H + 76, F_SMALL, C_TEXT_SEC);

        // Sort button
        int sortW = 112;
        int sortX = CONTENT_R - sortW;
        int pillY = TOP_H + 58;
        g.setColor(new Color(C_CARD, true));
        g.fillRoundRect(sortX, pillY, sortW, 22, 6, 6);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(sortX, pillY, sortW, 22, 6, 6);
        textCentered(g, sortMode.label, sortX + sortW / 2, pillY + 15, F_SMALL, C_TEXT_SEC);

        // Filter button
        int filterW = 92;
        int filterX = sortX - filterW - 8;
        g.setColor(new Color(C_CARD, true));
        g.fillRoundRect(filterX, pillY, filterW, 22, 6, 6);
        g.setColor(new Color(filterMode != FilterMode.ALL ? C_ACCENT : C_BORDER, true));
        g.drawRoundRect(filterX, pillY, filterW, 22, 6, 6);
        textCentered(g, "Filter: " + filterMode.label, filterX + filterW / 2, pillY + 15,
            F_SMALL, filterMode != FilterMode.ALL ? C_ACCENT : C_TEXT_SEC);
    }

    private int gridCols() {
        return selected != null ? 2 : 4;
    }

    private int gridWidth() {
        int total = CONTENT_R - CONTENT_X;
        return selected != null ? total - PANEL_W - PANEL_GAP : total;
    }

    private int cardWidth() {
        int cols = gridCols();
        return (gridWidth() - CARD_GAP * (cols - 1)) / cols;
    }

    private void drawGrid(Graphics2D g) {
        List<AbstractModule> modules = visible();
        int cols = gridCols();
        int cw = cardWidth();
        int visibleRows = Math.max(1, GRID_H / (CARD_H + CARD_GAP));
        int maxScroll = Math.max(0, (modules.size() + cols - 1) / cols - visibleRows);
        scroll = Math.max(0, Math.min(scroll, maxScroll));

        if (modules.isEmpty()) {
            text(g, "No modules match the current search or filter.", CONTENT_X, GRID_Y + 36, F_BODY, C_TEXT_SEC);
            return;
        }

        for (int i = scroll * cols; i < modules.size(); i++) {
            int slot = i - scroll * cols;
            int row = slot / cols;
            if (row >= visibleRows) break;
            int cx = CONTENT_X + (slot % cols) * (cw + CARD_GAP);
            int cy = GRID_Y + row * (CARD_H + CARD_GAP);
            AbstractModule m = modules.get(i);
            boolean hover = i == hoveredCard;
            boolean enabled = m.isEnabled();
            boolean isSelected = m == selected;

            g.setColor(new Color(hover ? C_CARD_HOVER : C_CARD, true));
            g.fillRoundRect(cx, cy, cw, CARD_H, 12, 12);
            int borderColor = isSelected ? C_ACCENT
                : enabled ? 0x686495ED
                : C_BORDER;
            g.setColor(new Color(borderColor, true));
            g.drawRoundRect(cx, cy, cw, CARD_H, 12, 12);

            // Top-left outline icon
            icon(g, m, cx + 22, cy + 23, enabled ? C_ACCENT : C_TEXT_MUTED);

            // Top-right toggle switch
            drawToggle(g, cx + cw - 44, cy + 14, enabled);
            text(g, enabled ? "ON" : "OFF", cx + cw - 72, cy + 26, F_TINY, enabled ? C_ACCENT : C_TEXT_SEC);

            // Module name
            text(g, fit(g, m.metadata().name(), cw - 24, F_CARD_TITLE),
                cx + 12, cy + 56, F_CARD_TITLE, C_TEXT);

            // Description (clear of gear icon if present)
            boolean hasSettings = !m.settings().isEmpty();
            String desc = m.metadata().description();
            if (desc != null && !desc.isEmpty()) {
                text(g, fit(g, desc, cw - (hasSettings ? 40 : 24), F_SMALL),
                    cx + 12, cy + 76, F_SMALL, C_TEXT_SEC);
            }

            // Category muted label
            text(g, label(m.metadata().category()), cx + 12, cy + CARD_H - 12, F_TINY, C_TEXT_MUTED);

            // Settings gear ONLY when module has settings
            if (hasSettings) {
                drawGear(g, cx + cw - 20, cy + CARD_H - 18, hover ? C_TEXT_SEC : C_TEXT_MUTED);
            }
        }
    }

    private void drawSettingsPanel(Graphics2D g) {
        int px = CONTENT_R - PANEL_W;
        int py = GRID_Y;
        int ph = H - FOOTER_H - py - 10;

        g.setColor(new Color(C_SIDEBAR, true));
        g.fillRoundRect(px, py, PANEL_W, ph, 12, 12);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(px, py, PANEL_W, ph, 12, 12);

        // Panel header: close, title, toggle
        text(g, "×", px + 14, py + 24, F_HEADING, C_TEXT_SEC);
        text(g, fit(g, selected.metadata().name(), PANEL_W - 94, F_SUBHEAD),
            px + 34, py + 23, F_SUBHEAD, C_TEXT);
        drawToggle(g, px + PANEL_W - 46, py + 12, selected.isEnabled());

        String desc = selected.metadata().description();
        if (desc != null && !desc.isEmpty()) {
            text(g, fit(g, desc, PANEL_W - 28, F_SMALL), px + 14, py + 43, F_SMALL, C_TEXT_SEC);
        }

        // Reset defaults button
        g.setColor(new Color(C_CARD, true));
        g.fillRoundRect(px + 14, py + 52, 96, 22, 6, 6);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(px + 14, py + 52, 96, 22, 6, 6);
        textCentered(g, "Reset defaults", px + 62, py + 67, F_TINY, C_TEXT_SEC);

        int cursorY = py + 84;
        g.setColor(new Color(C_BORDER, true));
        g.drawLine(px + 14, cursorY - 4, px + PANEL_W - 14, cursorY - 4);

        // Live preview for supported modules
        if (supportsPreview(selected)) {
            drawPreviewBox(g, selected, px + 14, cursorY, PANEL_W - 28, 62);
            cursorY += 70;
        }

        List<Setting<?>> settings = selected.settings();
        if (settings.isEmpty()) {
            text(g, "This module has no settings.", px + 14, cursorY + 24, F_SMALL, C_TEXT_MUTED);
            return;
        }

        int listH = py + ph - cursorY - 10;
        int visibleRows = Math.max(1, listH / ROW_H);
        int maxScroll = Math.max(0, settings.size() - visibleRows);
        panelScroll = Math.max(0, Math.min(panelScroll, maxScroll));

        for (int i = panelScroll; i < settings.size() && i < panelScroll + visibleRows; i++) {
            Setting<?> s = settings.get(i);
            int ry = cursorY + (i - panelScroll) * ROW_H;
            g.setColor(new Color(C_CARD, true));
            g.fillRoundRect(px + 12, ry, PANEL_W - 24, ROW_H - 6, 8, 8);
            text(g, fit(g, s.label(), 150, F_SMALL), px + 22, ry + 18, F_SMALL, C_TEXT);
            if (s.description() != null) {
                text(g, fit(g, s.description(), 150, F_TINY), px + 22, ry + 32, F_TINY, C_TEXT_MUTED);
            }
            drawPanelControl(g, s, px + 180, ry, PANEL_W - 198);
        }

        if (expanded != null) {
            drawChoices(g, px, cursorY, visibleRows);
        }
    }

    private void drawPanelControl(Graphics2D g, Setting<?> s, int cx, int ry, int cw) {
        if (s.type() == Setting.SettingType.BOOLEAN) {
            drawToggle(g, cx + cw - 34, ry + 13, Boolean.TRUE.equals(s.value()));
        } else if (s.type() == Setting.SettingType.NUMBER && s.range() != null) {
            Range r = s.range();
            int val = ((Number) s.value()).intValue();
            float t = (val - r.min) / (float) Math.max(1, r.max - r.min);
            int sw = cw - 34;
            g.setColor(new Color(C_TOGGLE_OFF, true));
            g.fillRoundRect(cx, ry + 20, sw, 4, 4, 4);
            g.setColor(new Color(C_ACCENT, true));
            g.fillRoundRect(cx, ry + 20, Math.max(4, Math.round(sw * t)), 4, 4, 4);
            g.setColor(Color.WHITE);
            g.fillOval(cx + Math.round(sw * t) - 5, ry + 17, 10, 10);
            text(g, String.valueOf(val), cx + sw + 6, ry + 25, F_TINY, C_TEXT_SEC);
        } else {
            g.setColor(new Color(C_SIDEBAR, true));
            g.fillRoundRect(cx, ry + 9, cw, 24, 6, 6);
            g.setColor(new Color(expanded == s || editing == s ? C_ACCENT : C_BORDER, true));
            g.drawRoundRect(cx, ry + 9, cw, 24, 6, 6);
            String val = editing == s ? editText : String.valueOf(s.value());
            int textX = cx + 8;
            if (s.type() == Setting.SettingType.COLOR && editing != s) {
                val = String.format(Locale.ROOT, "#%08X", (Integer) s.value());
                g.setColor(new Color((Integer) s.value(), true));
                g.fillRoundRect(cx + 6, ry + 13, 16, 16, 4, 4);
                textX = cx + 26;
            }
            if (s.type() == Setting.SettingType.KEYBIND) {
                val = waitingForKey && editing == s ? "Key..."
                    : Keyboard.getKeyName(((Number) s.value()).intValue());
            }
            text(g, fit(g, val, cw - (textX - cx) - 10, F_TINY), textX, ry + 25, F_TINY, C_TEXT);
        }
    }

    private void drawChoices(Graphics2D g, int px, int cursorY, int visibleRows) {
        if (expanded.choices() == null) return;
        int idx = selected.settings().indexOf(expanded) - panelScroll;
        if (idx < 0 || idx >= visibleRows) return;
        int cx = px + 180;
        int cw = PANEL_W - 198;
        int cy = cursorY + idx * ROW_H + 34;
        int ch = expanded.choices().size() * 24 + 6;
        if (cy + ch > H - FOOTER_H - 12) cy = cursorY + idx * ROW_H - ch;

        g.setColor(new Color(C_SIDEBAR, true));
        g.fillRoundRect(cx, cy, cw, ch, 8, 8);
        g.setColor(new Color(C_ACCENT, true));
        g.drawRoundRect(cx, cy, cw, ch, 8, 8);
        for (int i = 0; i < expanded.choices().size(); i++) {
            String choice = expanded.choices().get(i);
            if (choice.equals(expanded.value())) {
                g.setColor(new Color(C_CARD_HOVER, true));
                g.fillRoundRect(cx + 3, cy + 3 + i * 24, cw - 6, 22, 5, 5);
            }
            text(g, fit(g, choice, cw - 14, F_TINY), cx + 8, cy + 18 + i * 24, F_TINY,
                choice.equals(expanded.value()) ? C_ACCENT : C_TEXT);
        }
    }

    private boolean supportsPreview(AbstractModule m) {
        String id = m.metadata().id();
        return id.contains("crosshair") || id.contains("hit_color")
            || m.metadata().category() == ModuleCategory.HUD;
    }

    private void drawPreviewBox(Graphics2D g, AbstractModule m, int x, int y, int w, int h) {
        g.setColor(new Color(C_BG, true));
        g.fillRoundRect(x, y, w, h, 8, 8);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(x, y, w, h, 8, 8);
        text(g, "PREVIEW", x + 10, y + 14, F_TINY, C_TEXT_MUTED);
        int cx = x + w / 2;
        int cy = y + h / 2 + 4;
        String id = m.metadata().id();
        if (id.contains("crosshair")) {
            int color = colorSetting(m, "color", 0xFFFFFFFF);
            int size = Math.min(14, Math.max(3, intSetting(m, "size", 8)));
            int gap = Math.min(8, Math.max(1, intSetting(m, "gap", 4)));
            g.setColor(new Color(color, true));
            g.setStroke(new BasicStroke(Math.max(1, Math.min(4, intSetting(m, "thickness", 2)))));
            g.drawLine(cx - gap - size, cy, cx - gap, cy);
            g.drawLine(cx + gap, cy, cx + gap + size, cy);
            g.drawLine(cx, cy - gap - size, cx, cy - gap);
            g.drawLine(cx, cy + gap, cx, cy + gap + size);
        } else if (id.contains("hit_color")) {
            int color = colorSetting(m, "color", 0xFFFF5555);
            g.setColor(new Color(color, true));
            g.fillRoundRect(cx - 28, cy - 12, 56, 24, 6, 6);
            textCentered(g, "HIT", cx, cy + 4, F_TINY, C_TEXT);
        } else {
            g.setColor(new Color(0x90000000, true));
            g.fillRoundRect(cx - 48, cy - 12, 96, 24, 5, 5);
            textCentered(g, m.metadata().name(), cx, cy + 4, F_TINY, C_TEXT);
        }
    }

    private static int intSetting(AbstractModule m, String id, int def) {
        for (Setting<?> s : m.settings()) {
            if (s.id().equals(id) && s.value() instanceof Number) return ((Number) s.value()).intValue();
        }
        return def;
    }

    private static int colorSetting(AbstractModule m, String id, int def) {
        for (Setting<?> s : m.settings()) {
            if (s.id().equals(id) && s.value() instanceof Number) return ((Number) s.value()).intValue();
        }
        return def;
    }

    private void drawFooter(Graphics2D g) {
        text(g, "Aether · 1.8.9", 20, H - 12, F_SMALL, C_TEXT_MUTED);
        int enabled = 0;
        for (AbstractModule m : available) {
            if (m.isEnabled()) enabled++;
        }
        text(g, available.size() + " modules · " + enabled + " enabled",
            CONTENT_X, H - 12, F_SMALL, C_TEXT_MUTED);
        text(g, "ESC to close", W - 92, H - 12, F_SMALL, C_TEXT_MUTED);
    }

    private static void drawToggle(Graphics2D g, int x, int y, boolean on) {
        g.setColor(new Color(on ? C_ACCENT : C_TOGGLE_OFF, true));
        g.fillRoundRect(x, y, 32, 16, 16, 16);
        g.setColor(Color.WHITE);
        g.fillOval(on ? x + 18 : x + 2, y + 2, 12, 12);
    }

    private static void drawGear(Graphics2D g, int cx, int cy, int argb) {
        g.setColor(new Color(argb, true));
        g.setStroke(new BasicStroke(1.5F));
        g.drawOval(cx - 4, cy - 4, 8, 8);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3.0;
            g.drawLine(cx + (int) Math.round(4.5 * Math.cos(a)), cy + (int) Math.round(4.5 * Math.sin(a)),
                cx + (int) Math.round(6.5 * Math.cos(a)), cy + (int) Math.round(6.5 * Math.sin(a)));
        }
    }

    private void icon(Graphics2D g, AbstractModule module, int x, int y, int argb) {
        String name = module.metadata().name().toLowerCase(Locale.ROOT);
        g.setColor(new Color(argb, true));
        g.setStroke(new BasicStroke(1.75F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        if (name.contains("fps") || name.contains("speed")) {
            g.drawArc(x - 9, y - 7, 18, 18, 0, 180);
            g.drawLine(x, y + 2, x + 6, y - 5);
        } else if (name.contains("crosshair") || name.contains("hit")) {
            g.drawOval(x - 6, y - 6, 12, 12);
            g.drawLine(x - 10, y, x - 3, y);
            g.drawLine(x + 3, y, x + 10, y);
            g.drawLine(x, y - 10, x, y - 3);
            g.drawLine(x, y + 3, x, y + 10);
        } else if (name.contains("clock") || name.contains("time")) {
            g.drawOval(x - 9, y - 9, 18, 18);
            g.drawLine(x, y, x, y - 5);
            g.drawLine(x, y, x + 4, y + 3);
        } else if (name.contains("sky") || name.contains("bright") || name.contains("day")) {
            g.drawOval(x - 5, y - 5, 10, 10);
            for (int a = 0; a < 8; a++) {
                double rad = a * Math.PI / 4.0;
                g.drawLine(x + (int)(7 * Math.cos(rad)), y + (int)(7 * Math.sin(rad)),
                    x + (int)(10 * Math.cos(rad)), y + (int)(10 * Math.sin(rad)));
            }
        } else if (name.contains("fire")) {
            g.drawArc(x - 6, y - 9, 12, 18, 180, 180);
            g.drawArc(x - 2, y - 3, 5, 10, 180, 180);
        } else if (name.contains("zoom")) {
            g.drawOval(x - 8, y - 8, 13, 13);
            g.drawLine(x + 3, y + 3, x + 9, y + 9);
        } else if (name.contains("sound")) {
            g.drawPolygon(new int[]{x - 9, x - 4, x + 2, x + 2, x - 4, x - 9},
                new int[]{y - 3, y - 3, y - 8, y + 8, y + 3, y + 3}, 6);
            g.drawArc(x - 2, y - 8, 14, 16, -55, 110);
        } else if (name.contains("block") || name.contains("item") || name.contains("chunk")) {
            g.drawPolygon(new int[]{x, x + 9, x, x - 9},
                new int[]{y - 9, y - 4, y + 1, y - 4}, 4);
            g.drawLine(x - 9, y - 4, x - 9, y + 7);
            g.drawLine(x + 9, y - 4, x + 9, y + 7);
            g.drawLine(x, y + 1, x, y + 11);
            g.drawLine(x - 9, y + 7, x, y + 11);
            g.drawLine(x + 9, y + 7, x, y + 11);
        } else {
            g.drawRoundRect(x - 8, y - 7, 16, 14, 4, 4);
            g.drawLine(x - 4, y - 2, x + 4, y - 2);
            g.drawLine(x - 4, y + 3, x + 4, y + 3);
        }
    }

    private static void text(Graphics2D g, String value, int x, int baseline, Font font, int argb) {
        g.setFont(font);
        g.setColor(new Color(argb, true));
        g.drawString(value == null ? "" : value, x, baseline);
    }

    private static void textCentered(Graphics2D g, String value, int center, int baseline,
                                     Font font, int argb) {
        g.setFont(font);
        text(g, value, center - g.getFontMetrics().stringWidth(value) / 2, baseline, font, argb);
    }

    private static String fit(Graphics2D g, String value, int max, Font font) {
        if (value == null) return "";
        g.setFont(font);
        if (g.getFontMetrics().stringWidth(value) <= max) return value;
        while (!value.isEmpty() && g.getFontMetrics().stringWidth(value + "…") > max) {
            value = value.substring(0, value.length() - 1);
        }
        return value + "…";
    }

    private static String label(ModuleCategory category) {
        String name = category.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private List<AbstractModule> visible() {
        List<AbstractModule> result = new ArrayList<AbstractModule>();
        String query = search.toLowerCase(Locale.ROOT).trim();
        for (AbstractModule m : available) {
            if (category != null && m.metadata().category() != category) continue;
            if (filterMode == FilterMode.ENABLED && !m.isEnabled()) continue;
            if (filterMode == FilterMode.DISABLED && m.isEnabled()) continue;
            if (!query.isEmpty()
                && !m.metadata().name().toLowerCase(Locale.ROOT).contains(query)
                && !m.metadata().description().toLowerCase(Locale.ROOT).contains(query)
                && !label(m.metadata().category()).toLowerCase(Locale.ROOT).contains(query)) continue;
            result.add(m);
        }
        Collections.sort(result, new Comparator<AbstractModule>() {
            public int compare(AbstractModule a, AbstractModule b) {
                switch (sortMode) {
                    case NAME_DESC:
                        return b.metadata().name().compareToIgnoreCase(a.metadata().name());
                    case ENABLED_FIRST:
                        if (a.isEnabled() != b.isEnabled()) return a.isEnabled() ? -1 : 1;
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                    case DISABLED_FIRST:
                        if (a.isEnabled() != b.isEnabled()) return a.isEnabled() ? 1 : -1;
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                    default:
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
                }
            }
        });
        return result;
    }

    private int cardAt(int x, int y) {
        int gw = gridWidth();
        if (x < CONTENT_X || x > CONTENT_X + gw || y < GRID_Y || y > GRID_Y + GRID_H) return -1;
        int cols = gridCols();
        int cw = cardWidth();
        int col = (x - CONTENT_X) / (cw + CARD_GAP);
        int row = (y - GRID_Y) / (CARD_H + CARD_GAP);
        int visibleRows = Math.max(1, GRID_H / (CARD_H + CARD_GAP));
        if (col >= cols || row >= visibleRows
            || x - CONTENT_X - col * (cw + CARD_GAP) >= cw
            || y - GRID_Y - row * (CARD_H + CARD_GAP) >= CARD_H) return -1;
        int index = (row + scroll) * cols + col;
        return index < visible().size() ? index : -1;
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        int x = (int) ((mouseX - left) / scale);
        int y = (int) ((mouseY - top) / scale);

        if (x < 0 || x >= W || y < 0 || y >= H) {
            mc.displayGuiScreen(parent);
            return;
        }
        // Close button
        if (button == 0 && x >= W - 86 && x <= W - 18 && y >= 11 && y <= 37) {
            mc.displayGuiScreen(parent);
            return;
        }

        // Search box
        int sx = CONTENT_R - 230, sy = TOP_H + 16;
        if (button == 0 && x >= sx && x <= sx + 230 && y >= sy && y <= sy + 30) {
            if (!search.isEmpty() && x >= sx + 204) {
                search = "";
                scroll = 0;
            }
            searchFocused = true;
            dirty();
            return;
        }
        searchFocused = false;

        // Sidebar clicks
        if (button == 0 && x >= 14 && x <= SIDEBAR_W - 14) {
            int rowY = TOP_H + 34;
            if (y >= rowY && y < rowY + 28) {
                category = null; selected = null; scroll = 0; dirty(); return;
            }
            rowY += 32;
            if (y >= rowY && y < rowY + 28) {
                mc.displayGuiScreen(new GuiAetherCosmetics(this)); return;
            }
            rowY += 32;
            if (y >= rowY && y < rowY + 28) {
                mc.displayGuiScreen(new GuiAetherVideoSettings(this)); return;
            }
            rowY += 64;
            for (int idx = -1; idx < tabs.size(); idx++) {
                if (y >= rowY && y < rowY + 28) {
                    category = idx < 0 ? null : tabs.get(idx);
                    scroll = 0;
                    dirty();
                    return;
                }
                rowY += 32;
            }
        }

        // Sort & Filter pills
        if (button == 0 && y >= TOP_H + 58 && y <= TOP_H + 80) {
            int sortX = CONTENT_R - 112;
            int filterX = sortX - 100;
            if (x >= sortX && x <= CONTENT_R) {
                sortMode = sortMode.next(); scroll = 0; dirty(); return;
            }
            if (x >= filterX && x < sortX - 8) {
                filterMode = filterMode.next(); scroll = 0; dirty(); return;
            }
        }

        // Right-side settings panel
        if (selected != null && x >= CONTENT_R - PANEL_W && y >= GRID_Y && y <= H - FOOTER_H - 10) {
            clickSettingsPanel(x, y, button);
            dirty();
            return;
        }

        // Module grid cards
        int index = cardAt(x, y);
        if (index >= 0) {
            AbstractModule m = visible().get(index);
            int cols = gridCols();
            int cw = cardWidth();
            int cx = CONTENT_X + (index % cols) * (cw + CARD_GAP);
            int cy = GRID_Y + ((index - scroll * cols) / cols) * (CARD_H + CARD_GAP);
            if (button == 1) {
                selected = m; panelScroll = 0; expanded = null;
            } else if (button == 0) {
                if (x >= cx + cw - 76 && y <= cy + 36) {
                    m.toggle();
                } else if (!m.settings().isEmpty()) {
                    selected = m; panelScroll = 0; expanded = null;
                } else {
                    m.toggle();
                }
            }
            dirty();
        }
    }

    private void clickSettingsPanel(int x, int y, int button) {
        if (button != 0) return;
        int px = CONTENT_R - PANEL_W;
        int py = GRID_Y;
        if (x <= px + 34 && y <= py + 34) {
            selected = null; expanded = null; return;
        }
        if (x >= px + PANEL_W - 50 && y <= py + 34) {
            selected.toggle(); return;
        }
        if (x >= px + 14 && x <= px + 110 && y >= py + 52 && y <= py + 74) {
            for (Setting<?> s : selected.settings()) {
                resetSetting(s);
            }
            FabricModuleConfig.changed();
            return;
        }

        int cursorY = py + 84 + (supportsPreview(selected) ? 70 : 0);
        int ph = H - FOOTER_H - py - 10;
        int visibleRows = Math.max(1, (py + ph - cursorY - 10) / ROW_H);
        if (expanded != null && chooseAt(x, y, px, cursorY, visibleRows)) {
            return;
        }
        if (x >= px + 180 && y >= cursorY) {
            int row = (y - cursorY) / ROW_H;
            if (row >= 0 && row < visibleRows) {
                int idx = panelScroll + row;
                if (idx < selected.settings().size()) {
                    activate(selected.settings().get(idx), x, px + 180, PANEL_W - 198);
                }
            }
        } else {
            expanded = null;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void resetSetting(Setting s) {
        s.setValue(s.defaultValue());
    }

    private boolean chooseAt(int x, int y, int px, int cursorY, int visibleRows) {
        if (expanded == null || expanded.choices() == null) return false;
        int idx = selected.settings().indexOf(expanded) - panelScroll;
        if (idx < 0 || idx >= visibleRows) { expanded = null; return false; }
        int cx = px + 180, cw = PANEL_W - 198;
        int cy = cursorY + idx * ROW_H + 34;
        int ch = expanded.choices().size() * 24 + 6;
        if (cy + ch > H - FOOTER_H - 12) cy = cursorY + idx * ROW_H - ch;
        if (x < cx || x > cx + cw || y < cy || y >= cy + ch) { expanded = null; return false; }
        int choice = (y - cy - 3) / 24;
        if (choice >= 0 && choice < expanded.choices().size()) set(expanded, expanded.choices().get(choice));
        expanded = null;
        return true;
    }

    private void activate(Setting<?> setting, int x, int cx, int cw) {
        switch (setting.type()) {
            case BOOLEAN: set(setting, !Boolean.TRUE.equals(setting.value())); break;
            case NUMBER:
                dragging = setting;
                slide(setting, x, cx, cw);
                break;
            case CHOICE: expanded = expanded == setting ? null : setting; break;
            case TEXT:
            case COLOR:
                editing = setting;
                editText = setting.type() == Setting.SettingType.COLOR
                    ? String.format(Locale.ROOT, "%08X", (Integer) setting.value())
                    : String.valueOf(setting.value());
                break;
            case KEYBIND: editing = setting; waitingForKey = true; break;
            default: break;
        }
    }

    private void slide(Setting<?> setting, int x, int cx, int cw) {
        Range range = setting.range();
        if (range == null) return;
        int sw = cw - 34;
        float ratio = Math.max(0F, Math.min(1F, (x - cx) / (float) sw));
        set(setting, Math.round(range.min + ratio * (range.max - range.min)));
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static void set(Setting setting, Object value) {
        setting.setValue(value);
        FabricModuleConfig.changed();
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long elapsedTime) {
        if (button == 0 && dragging != null) {
            int px = CONTENT_R - PANEL_W;
            slide(dragging, (int) ((mouseX - left) / scale), px + 180, PANEL_W - 198);
            dirty();
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        dragging = null;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            int px = (int) ((Mouse.getEventX() * width / (float) mc.displayWidth - left) / scale);
            if (selected != null && px >= CONTENT_R - PANEL_W) {
                int max = Math.max(0, selected.settings().size() - 6);
                panelScroll = Math.max(0, Math.min(max, panelScroll + (wheel < 0 ? 1 : -1)));
                expanded = null;
            } else {
                int cols = gridCols();
                int visibleRows = Math.max(1, GRID_H / (CARD_H + CARD_GAP));
                int max = Math.max(0, (visible().size() + cols - 1) / cols - visibleRows);
                scroll = Math.max(0, Math.min(max, scroll + (wheel < 0 ? 1 : -1)));
            }
            dirty();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (waitingForKey && editing != null) {
            set(editing, keyCode == Keyboard.KEY_ESCAPE ? Keyboard.KEY_NONE : keyCode);
            editing = null;
            waitingForKey = false;
            dirty();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (expanded != null) expanded = null;
            else if (editing != null) editing = null;
            else if (selected != null) selected = null;
            else mc.displayGuiScreen(parent);
            dirty();
            return;
        }
        if (keyCode == Keyboard.KEY_F && isCtrlKeyDown()) searchFocused = true;
        if (editing != null) {
            if (keyCode == Keyboard.KEY_RETURN) {
                try {
                    if (editing.type() == Setting.SettingType.COLOR) {
                        set(editing, (int) Long.parseLong(editText.replace("#", ""), 16));
                    } else set(editing, editText);
                } catch (NumberFormatException ignored) {
                }
                editing = null;
            } else if (keyCode == Keyboard.KEY_BACK && !editText.isEmpty()) {
                editText = editText.substring(0, editText.length() - 1);
            } else if (isAllowedCharacter(typedChar) && editText.length() < 80) editText += typedChar;
        } else if (searchFocused) {
            if (keyCode == Keyboard.KEY_BACK && !search.isEmpty()) search = search.substring(0, search.length() - 1);
            else if (isAllowedCharacter(typedChar) && search.length() < 60 && !isCtrlKeyDown()) search += typedChar;
            scroll = 0;
        }
        dirty();
    }

    private static boolean isAllowedCharacter(char c) { return c >= 32 && c != 127; }

    private int stateHash() {
        int hash = 1;
        for (AbstractModule module : available) hash = 31 * hash + (module.isEnabled() ? 1 : 0);
        hash = 31 * hash + search.hashCode();
        hash = 31 * hash + scroll;
        hash = 31 * hash + panelScroll;
        hash = 31 * hash + hoveredCard;
        hash = 31 * hash + (searchFocused ? 1 : 0);
        hash = 31 * hash + sortMode.ordinal();
        hash = 31 * hash + filterMode.ordinal();
        hash = 31 * hash + (category == null ? 0 : category.ordinal());
        hash = 31 * hash + (selected == null ? 0 : selected.hashCode());
        hash = 31 * hash + editText.hashCode();
        hash = 31 * hash + (expanded == null ? 0 : expanded.hashCode());
        if (selected != null) for (Setting<?> setting : selected.settings())
            hash = 31 * hash + (setting.value() == null ? 0 : setting.value().hashCode());
        return hash;
    }

    private void dirty() { drawnState = Integer.MIN_VALUE; }

    /** Lets the isolated UI probe exercise the same mouse hitboxes as a player. */
    public void probeClick(int designX, int designY) {
        if (System.getenv("AETHER_PROBE") == null) return;
        mouseClicked(Math.round(left + designX * scale), Math.round(top + designY * scale), 0);
    }

    @Override
    public void onGuiClosed() {
        if (texture >= 0) TextureUtil.deleteTexture(texture);
        texture = -1;
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
