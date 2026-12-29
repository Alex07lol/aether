package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.module.setting.Range;
import dev.aether.module.setting.Setting;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;

/** Aether mod browser. The supersampled panel is cached until its state changes. */
public final class AetherModsScreen extends GuiScreen {

    /** Logical canvas dimensions (scaled to ~75% of screen). */
    private static final int W = 1040;
    private static final int H = 600;
    private static final int SS = 2;

    /** Centralized theme colour tokens (synced from AetherTheme). */
    private static int C_BG = 0xF5101216;
    private static int C_SIDEBAR = 0xFF15171C;
    private static int C_CARD = 0xFF1C1F26;
    private static int C_CARD_HOVER = 0xFF252932;
    private static int C_BORDER = 0xFF2C3039;
    private static int C_TEXT = 0xFFF0F2F5;
    private static int C_TEXT_SEC = 0xFFB0BAC8;
    private static int C_TEXT_MUTED = 0xFF929CAC;
    private static int C_ACCENT = 0xFF56D5FF;
    private static int C_TOGGLE_OFF = 0xFF383D46;
    private static int C_ERROR = 0xFFEF6464;

    private static int withAlpha(int argb, int alpha) {
        return (argb & 0x00FFFFFF) | ((alpha & 0xFF) << 24);
    }

    private static void applyTheme() {
        AetherTheme t = AetherTheme.current();
        C_BG = t.bg;
        C_SIDEBAR = t.sidebar;
        C_CARD = t.card;
        C_CARD_HOVER = t.cardHover;
        C_BORDER = t.border;
        C_TEXT = t.text;
        C_TEXT_SEC = t.textSec;
        C_TEXT_MUTED = t.textMuted;
        C_ACCENT = t.modsAccent;
        C_TOGGLE_OFF = t.toggleOff;
        C_ERROR = t.error;
    }

    /** Structural layout metrics. */
    private static final int TOP_H = 64;
    private static final int FOOTER_H = 34;
    private static final int SIDEBAR_W = 192;
    private static final int CONTENT_X = SIDEBAR_W + 24;
    private static final int CONTENT_R = W - 24;
    private static final int GRID_Y = TOP_H + 70;
    private static final int GRID_H = H - FOOTER_H - GRID_Y - 10;
    private static final int CARD_H = (GRID_H - 12) / 2;
    private static final int CARD_GAP = 12;
    private static final int PANEL_W = 312;
    private static final int PANEL_GAP = 16;
    private static final int ROW_H = 48;
    private static final int SCROLL_STEP_GRID = 76;
    private static final int SCROLL_STEP_PANEL = 40;
    private static final int WHEEL_SIZE = 120;
    private static final int PICKER_W = 224;
    private static final int PICKER_H = 212;
    private static final float SCROLL_SPEED = 18.0F;

    private static final Font F_BRAND;
    private static final Font F_HEADING;
    private static final Font F_SUBHEAD;
    private static final Font F_CARD_TITLE;
    private static final Font F_BODY;
    private static final Font F_SMALL;
    private static final Font F_TINY;

    static {
        Font display = MenuArt.fontResource("Tektur-SemiBold.ttf", MenuArt.font("SemiBold"));
        Font reg = MenuArt.fontResource("PlusJakartaSans-Regular.ttf", MenuArt.font("Regular"));
        Font med = MenuArt.fontResource("PlusJakartaSans-Medium.ttf", MenuArt.font("Medium"));
        Font semi = MenuArt.fontResource("PlusJakartaSans-SemiBold.ttf", MenuArt.font("SemiBold"));
        F_BRAND = display.deriveFont(17F);
        F_HEADING = display.deriveFont(22F);
        F_SUBHEAD = semi.deriveFont(13F);
        F_CARD_TITLE = semi.deriveFont(15F);
        F_BODY = med.deriveFont(14F);
        F_SMALL = reg.deriveFont(11.5F);
        F_TINY = med.deriveFont(10.5F);
    }

    private enum SortMode {
        FEATURED("Sort: Featured"),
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
    private SortMode sortMode = SortMode.FEATURED;
    private FilterMode filterMode = FilterMode.ALL;

    private AbstractModule selected;
    private Setting<?> editing;
    private Setting<?> dragging;
    private Setting<?> expanded;
    private Setting<?> colorPicker;
    private int colorDragMode;
    private float pickerHue;
    private float pickerSat;
    private float pickerVal = 1.0F;
    private int pickerAlpha = 255;
    private BufferedImage colorWheelImage;
    private BufferedImage canvasImage;
    private boolean searchFocused;
    private boolean waitingForKey;
    private String search = "";
    private String editText = "";
    private float scrollPx;
    private float targetScrollPx;
    private float panelScrollPx;
    private float targetPanelScrollPx;
    private long lastScrollNs;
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
        try {
            if (java.nio.file.Files.exists(favoritesPath()))
                favorites.addAll(java.nio.file.Files.readAllLines(favoritesPath(), java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException error) {
            System.err.println("[Aether] Could not load favorites: " + error);
        }
        available.clear();
        for (AbstractModule module : AbstractModule.modules()) {
            if (module.metadata().category() == ModuleCategory.COSMETICS
                || dev.aether.module.impl.graphics.CapeModule.ID.equals(module.metadata().id())) {
                continue;
            }
            available.add(module);
        }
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
        updateScroll();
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
        applyTheme();
        int state = stateHash();
        if (texture < 0 || state != drawnState) {
            drawImage();
            drawnState = state;
        }

        if (mc.theWorld == null) Gui.drawRect(0, 0, width, height, withAlpha(C_BG, 0xFF));

        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.disableAlpha();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.bindTexture(texture);
        Gui.drawModalRectWithCustomSizedTexture(Math.round(left), Math.round(top), 0, 0,
            Math.round(W * scale), Math.round(H * scale), W * scale, H * scale);
        GlStateManager.enableAlpha();
        GlStateManager.disableBlend();
    }

    private void drawImage() {
        if (canvasImage == null) {
            canvasImage = new BufferedImage(W * SS, H * SS, BufferedImage.TYPE_INT_ARGB);
        }
        Graphics2D g = canvasImage.createGraphics();
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, W * SS, H * SS);
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(SS, SS);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

        g.setColor(new Color(withAlpha(C_BG, 0xF2), true));
        g.fillRoundRect(0, 0, W - 1, H - 1, 36, 36);
        g.setColor(new Color(withAlpha(C_SIDEBAR, 0xCC), true));
        g.fillRoundRect(16, 84, 184, 472, 24, 24);
        g.setColor(new Color(withAlpha(C_BORDER, 0xCC), true));
        g.drawLine(0, TOP_H, W - 1, TOP_H);
        g.drawRoundRect(0, 0, W - 1, H - 1, 36, 36);

        drawTopBar(g);
        drawSidebar(g);
        drawHeader(g);
        drawGrid(g);
        if (selected != null) {
            drawSettingsPanel(g);
        }
        drawFooter(g);

        g.dispose();
        if (texture < 0) {
            texture = GL11.glGenTextures();
        }
        TextureUtil.uploadTextureImage(texture, canvasImage);
        GlStateManager.bindTexture(texture);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
    }

    private static final class Emblem {
        static final BufferedImage IMAGE = MenuArt.reduce(AetherMainMenuScreen.cropToInk(
            AetherMainMenuScreen.resourceImage("aether-emblem.png")), 46 * SS, 44 * SS);
    }

    private static final String[] NAV = {"Mods", "HUD Editor", "Video Settings"};
    private boolean favoritesOnly;
    private final java.util.Set<String> favorites = new java.util.HashSet<String>();

    private java.nio.file.Path favoritesPath() {
        return mc.mcDataDir.toPath().resolve("config/aether-favorites.txt");
    }

    private void toggleFavorite(AbstractModule module) {
        String id = module.metadata().id();
        if (!favorites.add(id)) favorites.remove(id);
        try {
            java.nio.file.Files.createDirectories(favoritesPath().getParent());
            java.nio.file.Files.write(favoritesPath(), favorites, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException error) {
            System.err.println("[Aether] Could not save favorites: " + error);
        }
    }

    private void drawTopBar(Graphics2D g) {
        g.drawImage(Emblem.IMAGE, 85, 10, 46, 44, null);
        for (int i = 0; i < NAV.length; i++) {
            int x = CONTENT_X + i * 144;
            g.setColor(new Color(i == 0 ? withAlpha(C_ACCENT, 0x36) : withAlpha(C_CARD, 0xCC), true));
            g.fillRoundRect(x, 15, 136, 34, 14, 14);
            textCentered(g, NAV[i], x + 68, 37, F_CARD_TITLE, i == 0 ? C_TEXT : C_TEXT_SEC);
        }
        ClientProfiles prof = ClientProfiles.current();
        g.setColor(new Color(withAlpha(C_CARD, 0xCC), true));
        g.fillRoundRect(654, 15, 134, 34, 14, 14);
        g.setColor(new Color(withAlpha(C_BORDER, 0xCC), true));
        g.drawRoundRect(654, 15, 134, 34, 14, 14);
        textCentered(g, "Profile: " + prof.label, 721, 37, F_SMALL,
            prof == ClientProfiles.CUSTOM ? C_TEXT_SEC : C_ACCENT);

        AetherTheme theme = AetherTheme.current();
        g.setColor(new Color(withAlpha(C_CARD, 0xCC), true));
        g.fillRoundRect(796, 15, 166, 34, 14, 14);
        g.setColor(new Color(withAlpha(C_BORDER, 0xCC), true));
        g.drawRoundRect(796, 15, 166, 34, 14, 14);
        g.setColor(new Color(theme.modsAccent, true));
        g.fillOval(810, 27, 10, 10);
        text(g, "Theme: " + theme.label, 826, 37, F_SMALL, C_TEXT);
        textCentered(g, "\u00d7", 998, 40, F_HEADING, C_TEXT);
    }

    private int categoryStep() {
        return Math.min(44, 452 / (tabs.size() + 2));
    }

    private void drawSidebar(Graphics2D g) {
        int h = categoryStep() - 4;
        for (int row = 0; row < tabs.size() + 2; row++) {
            int y = 94 + row * categoryStep();
            ModuleCategory cat = row < 2 ? null : tabs.get(row - 2);
            String name = row == 0 ? "All modules" : row == 1 ? "Favorites" : label(cat);
            boolean active = favoritesOnly ? row == 1 : row != 1 && category == cat;
            int count = 0;
            for (AbstractModule m : available) {
                if (row == 0 || (row == 1 ? favorites.contains(m.metadata().id()) : m.metadata().category() == cat)) count++;
            }
            if (active) {
                g.setColor(new Color(0x1AFFFFFF, true));
                g.fillRoundRect(24, y, 168, h, 16, 16);
                g.setColor(new Color(C_ACCENT, true));
                g.fillRoundRect(24, y + 6, 4, h - 12, 4, 4);
            }
            text(g, name, 38, y + h / 2 + 5, F_BODY.deriveFont(14F), active ? C_TEXT : C_TEXT_SEC);
            textCentered(g, String.valueOf(count), 169, y + h / 2 + 4, F_SMALL, C_TEXT_SEC);
        }
    }

    private void drawHeader(Graphics2D g) {
        g.setColor(new Color(withAlpha(C_SIDEBAR, 0xE6), true));
        g.fillRoundRect(CONTENT_X, 84, 548, 38, 16, 16);
        g.setColor(new Color(searchFocused ? C_ACCENT : C_TEXT_SEC, true));
        g.setStroke(new BasicStroke(2F));
        g.drawOval(231, 96, 12, 12);
        g.drawLine(241, 106, 247, 112);
        g.setStroke(new BasicStroke(1F));
        text(g, search.isEmpty() ? "Search mods" : fit(g, search, 462, F_BODY),
            258, 108, F_BODY, search.isEmpty() ? C_TEXT_SEC : C_TEXT);
        if (!search.isEmpty()) textCentered(g, "\u00d7", 745, 109, F_BRAND, C_TEXT_SEC);
        g.setColor(new Color(withAlpha(C_CARD, 0xCC), true));
        g.fillRoundRect(776, 84, 114, 38, 16, 16);
        g.fillRoundRect(902, 84, 114, 38, 16, 16);
        textCentered(g, "Filter: " + filterMode.label, 833, 108, F_SUBHEAD,
            filterMode == FilterMode.ALL ? C_TEXT_SEC : C_ACCENT);
        textCentered(g, sortMode.label, 959, 108, F_SUBHEAD, C_TEXT_SEC);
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

    private void updateScroll() {
        long now = System.nanoTime();
        float dt = lastScrollNs == 0L ? 0.016F
            : Math.min(0.05F, Math.max(0.001F, (now - lastScrollNs) / 1_000_000_000F));
        lastScrollNs = now;
        float alpha = 1.0F - (float) Math.exp(-dt * SCROLL_SPEED);
        scrollPx = stepScroll(scrollPx, targetScrollPx, alpha);
        panelScrollPx = stepScroll(panelScrollPx, targetPanelScrollPx, alpha);
    }

    private static float stepScroll(float current, float target, float alpha) {
        float diff = target - current;
        if (Math.abs(diff) < 0.25F) return target;
        return current + diff * alpha;
    }

    private float maxGridScroll(int moduleCount, int cols) {
        int totalRows = (moduleCount + cols - 1) / cols;
        if (totalRows <= 0) return 0F;
        int totalH = totalRows * CARD_H + (totalRows - 1) * CARD_GAP;
        return Math.max(0F, totalH - GRID_H);
    }

    private float maxPanelScroll(int settingCount, int listH) {
        if (settingCount <= 0) return 0F;
        int totalH = settingCount * ROW_H - 6;
        return Math.max(0F, totalH - listH);
    }

    private void resetGridScroll() {
        scrollPx = 0F;
        targetScrollPx = 0F;
    }

    private void resetPanelScroll() {
        panelScrollPx = 0F;
        targetPanelScrollPx = 0F;
    }

    private void drawGrid(Graphics2D g) {
        List<AbstractModule> modules = visible();
        int cols = gridCols();
        int cw = cardWidth();
        float maxScroll = maxGridScroll(modules.size(), cols);
        targetScrollPx = Math.max(0F, Math.min(targetScrollPx, maxScroll));
        scrollPx = Math.max(0F, Math.min(scrollPx, maxScroll));

        if (modules.isEmpty()) {
            text(g, "No modules match the current search or filter.", CONTENT_X, GRID_Y + 36, F_BODY, C_TEXT_SEC);
            return;
        }

        int stride = CARD_H + CARD_GAP;
        int totalRows = (modules.size() + cols - 1) / cols;
        int firstRow = Math.max(0, (int) Math.floor(scrollPx / stride));
        int lastRow = Math.min(totalRows - 1, (int) Math.floor((scrollPx + GRID_H) / stride));

        g.setClip(CONTENT_X - 1, GRID_Y, gridWidth() + 2, GRID_H);
        for (int row = firstRow; row <= lastRow; row++) {
            int cy = Math.round(GRID_Y + row * stride - scrollPx);
            for (int col = 0; col < cols; col++) {
                int i = row * cols + col;
                if (i >= modules.size()) break;
                int cx = CONTENT_X + col * (cw + CARD_GAP);
                AbstractModule m = modules.get(i);
                boolean hover = i == hoveredCard;
                boolean enabled = m.isEnabled();
                boolean isSelected = m == selected;

                g.setStroke(new BasicStroke(1F));
                g.setColor(new Color(hover ? withAlpha(C_CARD_HOVER, 0xCC) : withAlpha(C_CARD, 0x99), true));
                g.fillRoundRect(cx, cy, cw, CARD_H, 26, 26);
                g.setColor(new Color(isSelected ? C_ACCENT : withAlpha(C_BORDER, 0xCC), true));
                g.drawRoundRect(cx, cy, cw, CARD_H - 1, 26, 26);
                text(g, fit(g, m.metadata().name(), cw - 54, F_CARD_TITLE), cx + 14, cy + 29, F_CARD_TITLE, C_TEXT);
                drawHeart(g, cx + cw - 22, cy + 23, favorites.contains(m.metadata().id()));
                Graphics2D symbol = (Graphics2D) g.create();
                symbol.translate(cx + cw / 2, cy + 96);
                symbol.scale(2.6, 2.6);
                icon(symbol, m, 0, 0, C_TEXT);
                symbol.dispose();
                boolean settings = !m.settings().isEmpty();
                int width = cw - (settings ? 63 : 26);
                g.setColor(new Color(enabled ? withAlpha(C_ACCENT, 0x38) : withAlpha(C_TOGGLE_OFF, 0x88), true));
                g.fillRoundRect(cx + 13, cy + 159, width, 33, 14, 14);
                textCentered(g, enabled ? "ENABLED" : "DISABLED", cx + 13 + width / 2, cy + 180,
                    F_SUBHEAD, enabled ? C_ACCENT : C_TEXT_SEC);
                if (settings) drawGear(g, cx + cw - 26, cy + 175, C_TEXT);
            }
        }
        g.setClip(null);
        if (maxScroll > 0) {
            int thumb = Math.round(GRID_H * GRID_H / (GRID_H + maxScroll));
            g.setColor(new Color(C_ACCENT, true));
            g.fillRoundRect(CONTENT_X + gridWidth() + 6, GRID_Y + Math.round((GRID_H - thumb) * scrollPx / maxScroll), 4, thumb, 4, 4);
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
        text(g, "\u00d7", px + 14, py + 24, F_HEADING, C_TEXT_SEC);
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
        float maxScroll = maxPanelScroll(settings.size(), listH);
        targetPanelScrollPx = Math.max(0F, Math.min(targetPanelScrollPx, maxScroll));
        panelScrollPx = Math.max(0F, Math.min(panelScrollPx, maxScroll));

        int firstRow = Math.max(0, (int) Math.floor(panelScrollPx / ROW_H));
        int lastRow = Math.min(settings.size() - 1, (int) Math.floor((panelScrollPx + listH) / ROW_H));

        g.setClip(px + 10, cursorY, PANEL_W - 20, listH);
        for (int i = firstRow; i <= lastRow; i++) {
            Setting<?> s = settings.get(i);
            int ry = Math.round(cursorY + i * ROW_H - panelScrollPx);
            g.setColor(new Color(C_CARD, true));
            g.fillRoundRect(px + 12, ry, PANEL_W - 24, ROW_H - 6, 8, 8);
            text(g, fit(g, s.label(), 150, F_SMALL), px + 22, ry + 18, F_SMALL, C_TEXT);
            if (s.description() != null) {
                text(g, fit(g, s.description(), 150, F_TINY), px + 22, ry + 32, F_TINY, C_TEXT_MUTED);
            }
            drawPanelControl(g, s, px + 180, ry, PANEL_W - 198);
        }
        g.setClip(null);

        if (expanded != null) {
            drawChoices(g, px, cursorY, listH);
        }
        if (colorPicker != null) {
            drawColorPicker(g, px, cursorY, listH);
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
            g.setColor(new Color(expanded == s || editing == s || colorPicker == s ? C_ACCENT : C_BORDER, true));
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

    private void drawChoices(Graphics2D g, int px, int cursorY, int listH) {
        if (expanded.choices() == null) return;
        int idx = selected.settings().indexOf(expanded);
        if (idx < 0) return;
        int ry = Math.round(cursorY + idx * ROW_H - panelScrollPx);
        if (ry + ROW_H <= cursorY || ry >= cursorY + listH) return;
        int cx = px + 180;
        int cw = PANEL_W - 198;
        int cy = ry + 34;
        int ch = expanded.choices().size() * 24 + 6;
        if (cy + ch > H - FOOTER_H - 12) cy = ry - ch;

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

    private int[] colorPickerBounds(int px, int cursorY) {
        int idx = selected.settings().indexOf(colorPicker);
        int ry = Math.round(cursorY + Math.max(0, idx) * ROW_H - panelScrollPx);
        int popX = px + PANEL_W - PICKER_W - 12;
        int popY = ry + 36;
        if (popY + PICKER_H > H - FOOTER_H - 12) {
            popY = Math.max(GRID_Y + 6, ry - PICKER_H - 2);
        }
        popY = Math.max(GRID_Y + 6, Math.min(popY, H - FOOTER_H - PICKER_H - 10));
        return new int[]{popX, popY};
    }

    private BufferedImage wheelImage() {
        if (colorWheelImage != null) return colorWheelImage;
        int size = WHEEL_SIZE * SS;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        float center = (size - 1) / 2.0F;
        float radius = size / 2.0F - 1.5F;
        for (int y = 0; y < size; y++) {
            for (int x = 0; x < size; x++) {
                float dx = x - center;
                float dy = y - center;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist <= radius + 1.0F) {
                    float sat = Math.min(1.0F, dist / radius);
                    float hue = (float) ((Math.atan2(dy, dx) + Math.PI) / (2.0 * Math.PI));
                    int rgb = Color.HSBtoRGB(hue, sat, 1.0F) & 0x00FFFFFF;
                    int alpha = dist <= radius ? 255 : Math.max(0, Math.min(255, Math.round((radius + 1.0F - dist) * 255.0F)));
                    img.setRGB(x, y, (alpha << 24) | rgb);
                }
            }
        }
        colorWheelImage = img;
        return img;
    }

    private void syncPickerFromSetting(Setting<?> s) {
        int argb = s.value() instanceof Integer ? (Integer) s.value() : 0xFFFFFFFF;
        pickerAlpha = (argb >>> 24) & 0xFF;
        float[] hsb = Color.RGBtoHSB((argb >>> 16) & 0xFF, (argb >>> 8) & 0xFF, argb & 0xFF, null);
        pickerHue = hsb[0];
        pickerSat = hsb[1];
        pickerVal = hsb[2];
    }

    private void applyPickerToSetting() {
        if (colorPicker == null) return;
        int rgb = Color.HSBtoRGB(pickerHue, pickerSat, pickerVal) & 0x00FFFFFF;
        set(colorPicker, (pickerAlpha << 24) | rgb);
    }

    private void drawColorPicker(Graphics2D g, int px, int cursorY, int listH) {
        if (colorPicker == null) return;
        int[] bounds = colorPickerBounds(px, cursorY);
        int popX = bounds[0];
        int popY = bounds[1];

        g.setColor(new Color(withAlpha(C_SIDEBAR, 0xFA), true));
        g.fillRoundRect(popX, popY, PICKER_W, PICKER_H, 10, 10);
        g.setColor(new Color(C_ACCENT, true));
        g.drawRoundRect(popX, popY, PICKER_W, PICKER_H, 10, 10);

        int wx = popX + (PICKER_W - WHEEL_SIZE) / 2;
        int wy = popY + 12;
        g.drawImage(wheelImage(), wx, wy, WHEEL_SIZE, WHEEL_SIZE, null);

        float angle = (float) (pickerHue * 2.0 * Math.PI - Math.PI);
        float r = pickerSat * (WHEEL_SIZE / 2.0F - 2.0F);
        int sx = Math.round(wx + WHEEL_SIZE / 2.0F + (float) Math.cos(angle) * r);
        int sy = Math.round(wy + WHEEL_SIZE / 2.0F + (float) Math.sin(angle) * r);
        g.setColor(new Color(withAlpha(C_BG, 0xFF), true));
        g.fillOval(sx - 5, sy - 5, 10, 10);
        g.setColor(Color.WHITE);
        g.drawOval(sx - 4, sy - 4, 8, 8);

        int barX = popX + 14;
        int barW = PICKER_W - 28;
        int valY = wy + WHEEL_SIZE + 12;
        int fullHueRgb = Color.HSBtoRGB(pickerHue, pickerSat, 1.0F);
        g.setPaint(new java.awt.GradientPaint(barX, valY, Color.BLACK, barX + barW, valY, new Color(fullHueRgb)));
        g.fillRoundRect(barX, valY, barW, 10, 5, 5);
        g.setPaint(null);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(barX, valY, barW, 10, 5, 5);
        int vx = barX + Math.round(pickerVal * barW);
        g.setColor(Color.WHITE);
        g.fillOval(vx - 5, valY, 10, 10);

        int alphaY = valY + 18;
        int pureRgb = Color.HSBtoRGB(pickerHue, pickerSat, pickerVal) & 0x00FFFFFF;
        g.setColor(new Color(C_CARD, true));
        g.fillRoundRect(barX, alphaY, barW, 10, 5, 5);
        g.setPaint(new java.awt.GradientPaint(
            barX, alphaY, new Color(pureRgb, true),
            barX + barW, alphaY, new Color((255 << 24) | pureRgb, true)));
        g.fillRoundRect(barX, alphaY, barW, 10, 5, 5);
        g.setPaint(null);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(barX, alphaY, barW, 10, 5, 5);
        int ax = barX + Math.round((pickerAlpha / 255.0F) * barW);
        g.setColor(Color.WHITE);
        g.fillOval(ax - 5, alphaY, 10, 10);

        int footerY = alphaY + 18;
        int argb = (pickerAlpha << 24) | pureRgb;
        g.setColor(new Color(argb, true));
        g.fillRoundRect(barX, footerY, 20, 16, 4, 4);
        g.setColor(new Color(C_BORDER, true));
        g.drawRoundRect(barX, footerY, 20, 16, 4, 4);
        text(g, String.format(Locale.ROOT, "#%08X", argb), barX + 28, footerY + 12, F_TINY, C_TEXT);
        text(g, "Done", popX + PICKER_W - 40, footerY + 12, F_TINY, C_ACCENT);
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
        List<AbstractModule> mods = visible();
        String help = hoveredCard >= 0 && hoveredCard < mods.size()
            ? mods.get(hoveredCard).metadata().description()
            : "Select a mod to configure it or use the heart to save it to Favorites.";
        text(g, fit(g, help, 780, F_BODY), CONTENT_X, H - 12, F_BODY, C_TEXT_SEC);
    }

    private static void drawHeart(Graphics2D g, int x, int y, boolean favorite) {
        java.awt.geom.Path2D p = new java.awt.geom.Path2D.Float();
        p.moveTo(x, y + 8);
        p.curveTo(x - 18, y - 6, x - 5, y - 12, x, y - 5);
        p.curveTo(x + 5, y - 12, x + 18, y - 6, x, y + 8);
        g.setColor(new Color(favorite ? 0xFFFF7496 : C_TEXT, true));
        g.setStroke(new BasicStroke(2F));
        if (favorite) g.fill(p); else g.draw(p);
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
        if (name.contains("keystrokes")) {
            for (int i = -1; i <= 1; i++) g.drawRoundRect(x + i * 8 - 3, y + 1, 6, 6, 1, 1);
            g.drawRoundRect(x - 3, y - 7, 6, 6, 1, 1);
        } else if (name.contains("cps")) {
            g.drawRoundRect(x - 5, y - 9, 10, 18, 10, 10);
            g.drawLine(x, y - 9, x, y - 2);
            g.drawLine(x - 5, y - 2, x + 5, y - 2);
        } else if (name.contains("armor")) {
            g.drawPolygon(new int[]{x, x+8, x+7, x, x-7, x-8},
                new int[]{y-9, y-6, y+2, y+10, y+2, y-6}, 6);
        } else if (name.contains("potion")) {
            g.drawArc(x - 7, y - 4, 14, 14, 108, 324);
            g.drawLine(x - 4, y - 9, x + 4, y - 9);
            for (int i : new int[]{-2, 2}) g.drawLine(x+i, y-9, x+i, y-4);
            g.drawLine(x - 7, y + 3, x + 7, y + 3);
        } else if (name.contains("coordinates")) {
            g.drawArc(x-6, y-10, 12, 12, -25, 230);
            g.drawLine(x-5, y-1, x, y+10);
            g.drawLine(x+5, y-1, x, y+10);
            g.drawOval(x-2, y-6, 4, 4);
        } else if (name.contains("sprint")) {
            g.drawPolygon(new int[]{x+3,x-5,x,x-3,x+5,x}, new int[]{y-10,y+1,y+1,y+10,y-1,y-1},6);
        } else if (name.contains("freelook") || name.contains("view")) {
            g.drawArc(x-12, y-15, 24, 20, 210, 120);
            g.drawArc(x-12, y-5, 24, 20, 30, 120);
            g.drawOval(x-4, y-4, 8, 8);
        } else if (name.contains("fps") || name.contains("speed")) {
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
        while (!value.isEmpty() && g.getFontMetrics().stringWidth(value + "\u2026") > max) {
            value = value.substring(0, value.length() - 1);
        }
        return value + "\u2026";
    }

    private static String label(ModuleCategory category) {
        if (category == ModuleCategory.HUD) return "HUD";
        if (category == ModuleCategory.PVP) return "PvP";
        String name = category.name().toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(name.charAt(0)) + name.substring(1);
    }

    private static final List<String> FEATURED = java.util.Arrays.asList(
        "hud_keystrokes", "hud_cps", "hud_fps", "hud_armor", "hud_potions", "hud_coordinates",
        "toggle_sprint", "freelook");

    private static int featuredOrder(AbstractModule m) {
        int priority = FEATURED.indexOf(m.metadata().id());
        return priority < 0 ? FEATURED.size() : priority;
    }

    private List<AbstractModule> visible() {
        List<AbstractModule> result = new ArrayList<AbstractModule>();
        String query = search.toLowerCase(Locale.ROOT).trim();
        for (AbstractModule m : available) {
            if (favoritesOnly && !favorites.contains(m.metadata().id())) continue;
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
                    case FEATURED:
                        int priority = featuredOrder(a) - featuredOrder(b);
                        if (priority != 0) return priority;
                        return a.metadata().name().compareToIgnoreCase(b.metadata().name());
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
        int stride = CARD_H + CARD_GAP;
        float contentY = (y - GRID_Y) + scrollPx;
        int col = (x - CONTENT_X) / (cw + CARD_GAP);
        int row = (int) Math.floor(contentY / stride);
        float inRowY = contentY - row * stride;
        if (col >= cols || row < 0 || inRowY >= CARD_H
            || x - CONTENT_X - col * (cw + CARD_GAP) >= cw) return -1;
        int index = row * cols + col;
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
        if (button == 0 && x >= 980 && x <= 1016 && y >= 14 && y <= 50) {
            mc.displayGuiScreen(parent);
            return;
        }
        searchFocused = button == 0 && x >= CONTENT_X && x < 764 && y >= 84 && y < 122;
        dirty();
        if (searchFocused) {
            if (x >= 726) { search = ""; resetGridScroll(); }
            return;
        }
        if ((button == 0 || button == 1) && y >= 15 && y < 49 && x >= 654 && x < 788) {
            ClientProfiles.cycle(button == 1 ? -1 : 1);
            dirty();
            return;
        }
        if ((button == 0 || button == 1) && y >= 15 && y < 49 && x >= 796 && x < 962) {
            AetherTheme.cycle(button == 1 ? -1 : 1);
            applyTheme();
            dirty();
            return;
        }
        if (button == 0 && y >= 15 && y < 49 && x >= CONTENT_X && x < CONTENT_X + NAV.length * 144) {
            if ((x - CONTENT_X) % 144 >= 136) return;
            switch ((x - CONTENT_X) / 144) {
                case 0: selectCategory(0); break;
                case 1: mc.displayGuiScreen(new GuiAetherHudEditor(this)); break;
                case 2: mc.displayGuiScreen(new GuiAetherVideoSettings(this)); break;
            }
            return;
        }
        if (button == 0 && x >= 24 && x < 192 && y >= 94) {
            int row = (y - 94) / categoryStep();
            if (row < tabs.size() + 2 && (y - 94) % categoryStep() < categoryStep() - 4) selectCategory(row);
            return;
        }
        if (button == 0 && y >= 84 && y < 122) {
            if (x >= 902 && x < CONTENT_R) { sortMode = sortMode.next(); resetGridScroll(); }
            if (x >= 776 && x < 890) { filterMode = filterMode.next(); resetGridScroll(); }
            return;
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
            int cy = Math.round(GRID_Y + (index / cols) * (CARD_H + CARD_GAP) - scrollPx);
            if (button == 1) {
                selected = m; resetPanelScroll(); expanded = null; colorPicker = null;
            } else if (button == 0) {
                if (x >= cx + cw - 40 && y <= cy + 41) {
                    toggleFavorite(m);
                } else if (x >= cx + 13 && x < cx + cw - 50 && y >= cy + 159 && y < cy + 192) {
                    toggleModuleAndPlace(m);
                } else if (!m.settings().isEmpty()) {
                    selected = m; resetPanelScroll(); expanded = null; colorPicker = null;
                } else {
                    toggleModuleAndPlace(m);
                }
            }
            dirty();
        }
    }

    private void selectCategory(int row) {
        favoritesOnly = row == 1;
        category = row < 2 ? null : tabs.get(row - 2);
        selected = null;
        expanded = null;
        colorPicker = null;
        resetGridScroll();
        dirty();
    }

    private void clickSettingsPanel(int x, int y, int button) {
        if (button != 0) return;
        int px = CONTENT_R - PANEL_W;
        int py = GRID_Y;
        if (x <= px + 34 && y <= py + 34) {
            selected = null; expanded = null; return;
        }
        if (x >= px + PANEL_W - 50 && y <= py + 34) {
            toggleModuleAndPlace(selected); return;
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
        int listH = py + ph - cursorY - 10;
        if (colorPicker != null && clickColorPicker(x, y, px, cursorY)) {
            return;
        }
        if (expanded != null && chooseAt(x, y, px, cursorY, listH)) {
            return;
        }
        if (x >= px + 180 && y >= cursorY && y <= py + ph - 10) {
            int idx = (int) Math.floor((y - cursorY + panelScrollPx) / ROW_H);
            if (idx >= 0 && idx < selected.settings().size()) {
                activate(selected.settings().get(idx), x, px + 180, PANEL_W - 198);
            }
        } else {
            expanded = null;
            colorPicker = null;
        }
    }

    private boolean clickColorPicker(int x, int y, int px, int cursorY) {
        int[] bounds = colorPickerBounds(px, cursorY);
        int popX = bounds[0];
        int popY = bounds[1];
        if (x < popX || x > popX + PICKER_W || y < popY || y > popY + PICKER_H) {
            colorPicker = null;
            colorDragMode = 0;
            return false;
        }
        int wx = popX + (PICKER_W - WHEEL_SIZE) / 2;
        int wy = popY + 12;
        int barX = popX + 14;
        int barW = PICKER_W - 28;
        int valY = wy + WHEEL_SIZE + 12;
        int alphaY = valY + 18;
        int footerY = alphaY + 18;

        if (y >= wy && y <= wy + WHEEL_SIZE && x >= wx && x <= wx + WHEEL_SIZE) {
            colorDragMode = 1;
            updateWheelFromPoint(x, y, wx, wy);
            return true;
        }
        if (x >= barX && x <= barX + barW && y >= valY - 3 && y <= valY + 13) {
            colorDragMode = 2;
            pickerVal = Math.max(0F, Math.min(1F, (x - barX) / (float) barW));
            applyPickerToSetting();
            return true;
        }
        if (x >= barX && x <= barX + barW && y >= alphaY - 3 && y <= alphaY + 13) {
            colorDragMode = 3;
            pickerAlpha = Math.round(Math.max(0F, Math.min(1F, (x - barX) / (float) barW)) * 255.0F);
            applyPickerToSetting();
            return true;
        }
        if (y >= footerY && x >= popX + PICKER_W - 56) {
            colorPicker = null;
            colorDragMode = 0;
            return true;
        }
        return true;
    }

    private void updateWheelFromPoint(int x, int y, int wx, int wy) {
        float cx = wx + WHEEL_SIZE / 2.0F;
        float cy = wy + WHEEL_SIZE / 2.0F;
        float radius = WHEEL_SIZE / 2.0F - 2.0F;
        float dx = x - cx;
        float dy = y - cy;
        float dist = (float) Math.sqrt(dx * dx + dy * dy);
        pickerSat = Math.max(0F, Math.min(1F, dist / radius));
        pickerHue = (float) ((Math.atan2(dy, dx) + Math.PI) / (2.0 * Math.PI));
        applyPickerToSetting();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void resetSetting(Setting s) {
        s.setValue(s.defaultValue());
    }

    private boolean chooseAt(int x, int y, int px, int cursorY, int listH) {
        if (expanded == null || expanded.choices() == null) return false;
        int idx = selected.settings().indexOf(expanded);
        if (idx < 0) { expanded = null; return false; }
        int ry = Math.round(cursorY + idx * ROW_H - panelScrollPx);
        if (ry + ROW_H <= cursorY || ry >= cursorY + listH) { expanded = null; return false; }
        int cx = px + 180, cw = PANEL_W - 198;
        int cy = ry + 34;
        int ch = expanded.choices().size() * 24 + 6;
        if (cy + ch > H - FOOTER_H - 12) cy = ry - ch;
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
            case CHOICE:
                colorPicker = null;
                expanded = expanded == setting ? null : setting;
                break;
            case COLOR:
                expanded = null;
                editing = null;
                if (colorPicker == setting) {
                    colorPicker = null;
                } else {
                    colorPicker = setting;
                    syncPickerFromSetting(setting);
                }
                break;
            case TEXT:
                editing = setting;
                editText = String.valueOf(setting.value());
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
        if (button != 0) return;
        int lx = (int) ((mouseX - left) / scale);
        int ly = (int) ((mouseY - top) / scale);
        if (dragging != null) {
            int px = CONTENT_R - PANEL_W;
            slide(dragging, lx, px + 180, PANEL_W - 198);
            dirty();
        } else if (colorPicker != null && colorDragMode != 0 && selected != null) {
            int px = CONTENT_R - PANEL_W;
            int py = GRID_Y;
            int cursorY = py + 84 + (supportsPreview(selected) ? 70 : 0);
            int[] bounds = colorPickerBounds(px, cursorY);
            int popX = bounds[0], popY = bounds[1];
            int wx = popX + (PICKER_W - WHEEL_SIZE) / 2;
            int wy = popY + 12;
            int barX = popX + 14;
            int barW = PICKER_W - 28;
            if (colorDragMode == 1) {
                updateWheelFromPoint(lx, ly, wx, wy);
            } else if (colorDragMode == 2) {
                pickerVal = Math.max(0F, Math.min(1F, (lx - barX) / (float) barW));
                applyPickerToSetting();
            } else if (colorDragMode == 3) {
                pickerAlpha = Math.round(Math.max(0F, Math.min(1F, (lx - barX) / (float) barW)) * 255.0F);
                applyPickerToSetting();
            }
            dirty();
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        dragging = null;
        colorDragMode = 0;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0) {
            float steps = -wheel / 120.0F;
            int px = (int) ((Mouse.getEventX() * width / (float) mc.displayWidth - left) / scale);
            if (selected != null && px >= CONTENT_R - PANEL_W) {
                int py = GRID_Y;
                int ph = H - FOOTER_H - py - 10;
                int cursorY = py + 84 + (supportsPreview(selected) ? 70 : 0);
                int listH = py + ph - cursorY - 10;
                float max = maxPanelScroll(selected.settings().size(), listH);
                targetPanelScrollPx = Math.max(0F, Math.min(max, targetPanelScrollPx + steps * SCROLL_STEP_PANEL));
                expanded = null;
                colorPicker = null;
            } else {
                float max = maxGridScroll(visible().size(), gridCols());
                targetScrollPx = Math.max(0F, Math.min(max, targetScrollPx + steps * SCROLL_STEP_GRID));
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
            if (colorPicker != null) colorPicker = null;
            else if (expanded != null) expanded = null;
            else if (editing != null) editing = null;
            else if (selected != null) selected = null;
            else mc.displayGuiScreen(mc.theWorld != null ? null : parent);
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
            resetGridScroll();
        }
        dirty();
    }

    private static boolean isAllowedCharacter(char c) { return c >= 32 && c != 127; }

    private int stateHash() {
        int hash = 1;
        for (AbstractModule module : available) hash = 31 * hash + (module.isEnabled() ? 1 : 0);
        hash = 31 * hash + search.hashCode();
        hash = 31 * hash + Math.round(scrollPx * SS);
        hash = 31 * hash + Math.round(panelScrollPx * SS);
        hash = 31 * hash + hoveredCard;
        hash = 31 * hash + (searchFocused ? 1 : 0);
        hash = 31 * hash + sortMode.ordinal();
        hash = 31 * hash + filterMode.ordinal();
        hash = 31 * hash + AetherTheme.current().ordinal();
        hash = 31 * hash + ClientProfiles.current().ordinal();
        hash = 31 * hash + (category == null ? 0 : category.ordinal());
        hash = 31 * hash + (selected == null ? 0 : selected.hashCode());
        hash = 31 * hash + editText.hashCode();
        hash = 31 * hash + (expanded == null ? 0 : expanded.hashCode());
        hash = 31 * hash + (colorPicker == null ? 0 : colorPicker.hashCode());
        if (selected != null) for (Setting<?> setting : selected.settings())
            hash = 31 * hash + (setting.value() == null ? 0 : setting.value().hashCode());
        return hash;
    }

    private void dirty() { drawnState = Integer.MIN_VALUE; }

    private void toggleModuleAndPlace(AbstractModule m) {
        boolean wasEnabled = m.isEnabled();
        m.toggle();
        if (!wasEnabled && m.isEnabled() && m instanceof HudTextModule) {
            mc.displayGuiScreen(new GuiAetherHudEditor(this, (HudTextModule) m));
        }
    }

    /** Lets the isolated UI probe exercise the same mouse hitboxes as a player. */
    public void probeClick(int designX, int designY) {
        if (System.getenv("AETHER_PROBE") == null && !Boolean.getBoolean("aether.verifyMenu")) return;
        mouseClicked(Math.round(left + designX * scale), Math.round(top + designY * scale), 0);
    }

    public boolean probeFavorite(boolean details) {
        List<AbstractModule> cards = visible();
        return favoritesOnly && cards.size() == 1 && "hud_keystrokes".equals(cards.get(0).metadata().id())
            && (details ? selected == cards.get(0) : selected == null);
    }

    @Override
    public void onGuiClosed() {
        if (texture >= 0) TextureUtil.deleteTexture(texture);
        texture = -1;
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
