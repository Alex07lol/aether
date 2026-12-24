package dev.aether.menu;

import dev.aether.AetherClient;
import dev.aether.animation.Anim;
import dev.aether.animation.Easing;
import dev.aether.forge189.font.AetherFontManager.Face;
import dev.aether.gui.AetherFont;
import dev.aether.gui.core.AetherUiScreen;
import dev.aether.menu.impl.AppearanceCategory;
import dev.aether.menu.impl.CosmeticsCategory;
import dev.aether.menu.impl.HomeCategory;
import dev.aether.menu.impl.ModsCategory;
import dev.aether.menu.impl.ProfilesCategory;
import dev.aether.menu.impl.SettingsCategory;
import dev.aether.module.ClientModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.ui.GuiSection;
import dev.aether.ui.Rect;
import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiIcon;
import dev.aether.ui.UiScale;
import dev.aether.ui.UiTheme;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.List;

/**
 * The redesigned Aether client window:
 * <ul>
 *   <li>Responsive centered window (~75% of logical screen width and height, 12px radius, 96% opacity).</li>
 *   <li>Top bar with A E T H E R branding on the left, Settings and Close actions on the right.</li>
 *   <li>Left sidebar divided into Workspace (Modules, HUD Editor, Cosmetics, Profiles, Appearance)
 *       and dynamic Categories (All Modules + live module categories with compact counts).</li>
 *   <li>Footer bar showing client version on the left and contextual status + ESC hint on the right.</li>
 * </ul>
 */
public final class AetherMenuScreen extends GuiScreen implements AetherUiScreen {

    public static final float SIDEBAR_W = 148.0F;
    /** Alias preserved for CommandPaletteView and MenuCategory layout compatibility. */
    public static final float RAIL_W = SIDEBAR_W;
    public static final float HEADER_H = 36.0F;
    public static final float FOOTER_H = 26.0F;
    public static final float RADIUS = 12.0F;

    private static final int WINDOW_ALPHA = 245; // ~96% opacity
    private static final int SHADOW_STRENGTH = 4;

    private static final float SIDEBAR_PAD_X = 10.0F;
    private static final float SIDEBAR_ROW_H = 21.0F;
    private static final float SIDEBAR_ROW_GAP = 2.0F;

    private final AetherClient client;
    private final GuiScreen parent;

    private final Anim intro = new Anim(0.0F, 135.0F, Easing.EASE_OUT_QUAD);

    private MenuCategory[] categories;
    private int activeIndex;

    /** The Ctrl+K overlay, created with the categories and drawn over the content. */
    private CommandPaletteView palette;

    private boolean opened;
    private float lastMouseX;
    private float lastMouseY;

    /** Cached category counts so we don't recount every frame. */
    private List<ModuleCategory> cachedCategories;
    private int[] cachedCategoryCounts;
    private int cachedTotalModules;

    public AetherMenuScreen(AetherClient client) {
        this(client, null, GuiSection.MODULES);
    }

    public AetherMenuScreen(AetherClient client, GuiSection section) {
        this(client, null, section);
    }

    public AetherMenuScreen(AetherClient client, GuiScreen parent, GuiSection section) {
        this.client = client;
        this.parent = parent;
        this.activeIndex = indexOf(section);
    }

    private static int indexOf(GuiSection section) {
        if (section == GuiSection.HUD) {
            return indexOf(GuiSection.MODULES);
        }
        int index = section.ordinal();
        return index > GuiSection.HUD.ordinal() ? index - 1 : index;
    }

    /** The section the menu is currently showing (debug and tests). */
    public GuiSection visibleSection() {
        GuiSection[] ordered = GuiSection.ordered();
        int index = activeIndex;
        return index >= GuiSection.HUD.ordinal() ? ordered[index + 1] : ordered[index];
    }

    /** Opens a specific module category in the Mods list. */
    public void focusCategory(ModuleCategory category) {
        showCategory(indexOf(GuiSection.MODULES));
        ModsCategory mods = category(ModsCategory.class);
        if (mods != null) {
            mods.focusCategory(category);
        }
    }

    /* ── geometry ───────────────────────────────────────────────────────── */

    public float windowW() {
        float avail = UiScale.menuWidth();
        return Math.max(460.0F, Math.min(860.0F, avail * 0.75F));
    }

    public float windowH() {
        float avail = UiScale.menuHeight();
        return Math.max(300.0F, Math.min(540.0F, avail * 0.75F));
    }

    public float windowX() {
        return (UiScale.menuWidth() - windowW()) / 2.0F;
    }

    public float windowY() {
        return (UiScale.menuHeight() - windowH()) / 2.0F;
    }

    public float mouseX() {
        return lastMouseX;
    }

    public float mouseY() {
        return lastMouseY;
    }

    public boolean mouseDown() {
        return org.lwjgl.input.Mouse.isButtonDown(0);
    }

    /* ── lifecycle ──────────────────────────────────────────────────────── */

    @Override
    public void initGui() {
        if (categories == null) {
            categories = new MenuCategory[] {
                new HomeCategory(this, client),
                new ModsCategory(this, client),
                new CosmeticsCategory(this, client),
                new AppearanceCategory(this, client),
                new ProfilesCategory(this, client),
                new SettingsCategory(this, client),
            };
        }
        if (palette == null) {
            palette = new CommandPaletteView(this, client);
        }
        refreshSidebarCounts();
        if (!opened) {
            opened = true;
            if (client.preferences().uiAnimations()) {
                intro.set(0.0F);
                intro.target(1.0F);
            } else {
                intro.set(1.0F);
                intro.target(1.0F);
            }
            showCategory(activeIndex);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private void refreshSidebarCounts() {
        List<ClientModule> all = client.modules().userVisible();
        this.cachedTotalModules = all.size();
        this.cachedCategories = client.modules().userVisibleCategories();
        this.cachedCategoryCounts = new int[cachedCategories.size()];
        for (int i = 0; i < cachedCategories.size(); i++) {
            ModuleCategory cat = cachedCategories.get(i);
            int count = 0;
            for (ClientModule m : all) {
                if (m.metadata().category() == cat) {
                    count++;
                }
            }
            cachedCategoryCounts[i] = count;
        }
    }

    private void showCategory(int index) {
        this.activeIndex = Math.max(0, Math.min(categories.length - 1, index));
        categories[activeIndex].onShow();
    }

    public MenuCategory active() {
        return categories[activeIndex];
    }

    /* ── navigation helpers ─────────────────────────────────────────────── */

    public void debugNavigate(GuiSection section) {
        showCategory(indexOf(section));
    }

    @SuppressWarnings("unchecked")
    public <T extends MenuCategory> T category(Class<T> type) {
        for (MenuCategory category : categories) {
            if (type.isInstance(category)) {
                return (T) category;
            }
        }
        return null;
    }

    public void navigateTo(GuiSection section) {
        showCategory(indexOf(section));
    }

    public void openModuleSettings(String moduleId) {
        showCategory(indexOf(GuiSection.MODULES));
        ModsCategory mods = category(ModsCategory.class);
        if (mods != null) {
            mods.openSettings(moduleId);
        }
    }

    public void openPalette() {
        if (palette == null) {
            palette = new CommandPaletteView(this, client);
        }
        if (!palette.isOpen()) {
            palette.toggle();
        }
    }

    public void closePalette() {
        if (palette != null && palette.isOpen()) {
            palette.toggle();
        }
    }

    public void debugPaletteQuery(String query) {
        openPalette();
        client.palette().query(query);
    }

    @Override
    public void onGuiClosed() {
        for (MenuCategory category : categories) {
            category.dispose();
        }
    }

    /* ── rendering ──────────────────────────────────────────────────────── */

    @Override
    public void drawScreen(int rawMouseX, int rawMouseY, float partialTicks) {
        float mx = UiScale.menuFromGui(rawMouseX);
        float my = UiScale.menuFromGui(rawMouseY);
        this.lastMouseX = mx;
        this.lastMouseY = my;

        UiTheme.apply(client.theme().palette(), client.preferences().customAccent());

        if (client.preferences().uiAnimations()) {
            intro.update();
        } else {
            intro.set(1.0F);
        }
        active().update();

        drawBackdrop();
        UiCanvas.begin();
        try {
            drawWindow(mx, my);
            if (palette != null) {
                palette.draw(mx, my);
            }
        } finally {
            UiCanvas.end();
        }
    }

    private void drawBackdrop() {
        UiCanvas.begin();
        try {
            boolean inWorld = mc != null && mc.theWorld != null;
            if (inWorld) {
                int dimAlpha = client.preferences().uiBlur() ? 145 : 110;
                UiCanvas.roundRect(0, 0, UiScale.menuWidth(), UiScale.menuHeight(), 0.0F,
                    UiTheme.withAlpha(0x080A0E, dimAlpha));
            } else {
                UiCanvas.roundRect(0, 0, UiScale.menuWidth(), UiScale.menuHeight(), 0.0F,
                    UiTheme.withAlpha(0x080A0E, 238));
            }
        } finally {
            UiCanvas.end();
        }
    }

    private void drawWindow(float mx, float my) {
        float t = intro.value();
        float scale = 0.97F + 0.03F * t;
        float alpha = Math.min(1.0F, t * 1.25F);
        float w = windowW();
        float h = windowH();
        float wx = windowX();
        float wy = windowY();
        float cx = wx + w / 2.0F;
        float cy = wy + h / 2.0F;
        float x = cx - w * scale / 2.0F;
        float y = cy - h * scale / 2.0F;

        UiCanvas.softShadow(x, y, w, h, RADIUS,
            UiTheme.withAlpha(0x000000, Math.round(120 * alpha)), SHADOW_STRENGTH);
        UiCanvas.roundRect(x, y, w, h, RADIUS,
            UiTheme.withAlpha(UiTheme.sheet(), Math.round(WINDOW_ALPHA * alpha)));

        UiCanvas.scissor(x, y, w, h);
        try {
            // Left sidebar background (#15171C)
            UiCanvas.roundRectVarying(wx, wy + HEADER_H, SIDEBAR_W, h - HEADER_H,
                0.0F, 0.0F, 0.0F, RADIUS,
                UiTheme.withAlpha(UiTheme.sidebar(), Math.round(248 * alpha)));

            // Structural dividers (1px subtle borders)
            int border = UiTheme.border();
            UiCanvas.roundRect(wx, wy + HEADER_H - 1.0F, w, 1.0F, 0.0F, border);
            UiCanvas.roundRect(wx + SIDEBAR_W - 1.0F, wy + HEADER_H, 1.0F, h - HEADER_H, 0.0F, border);
            UiCanvas.roundRect(wx, wy + h - FOOTER_H, w, 1.0F, 0.0F, border);

            drawTopBar(wx, wy, w, mx, my);
            drawSidebar(wx, wy + HEADER_H, h - HEADER_H - FOOTER_H, mx, my);
            drawFooter(wx, wy + h - FOOTER_H, w);

            // Active page content
            MenuCategory category = active();
            float rise = client.preferences().uiAnimations() ? (1.0F - category.transition) * 14.0F : 0.0F;
            UiCanvas.scissor(wx + SIDEBAR_W, wy + HEADER_H, w - SIDEBAR_W, h - HEADER_H - FOOTER_H);
            org.lwjgl.opengl.GL11.glPushMatrix();
            org.lwjgl.opengl.GL11.glTranslatef(0.0F, rise, 0.0F);
            try {
                category.draw(mx, my - rise);
            } finally {
                org.lwjgl.opengl.GL11.glPopMatrix();
                UiCanvas.clearScissor();
            }
        } finally {
            UiCanvas.clearScissor();
        }

        // Subtle outer border around the main window
        UiCanvas.outline(x, y, w, h, RADIUS, UiTheme.border(), 1.0F);
    }

    private void drawTopBar(float wx, float wy, float w, float mx, float my) {
        // Brand mark + "A E T H E R"
        float brandY = wy + (HEADER_H - AetherFont.height(12.0F)) / 2.0F;
        UiCanvas.roundRect(wx + 14.0F, wy + (HEADER_H - 10.0F) / 2.0F, 3.0F, 10.0F, 1.5F, UiTheme.accent());
        AetherFont.draw(12.0F, Face.SEMIBOLD, "A E T H E R", wx + 23.0F, brandY, UiTheme.text());

        // Top-right actions: Settings and Close
        Rect closeBtn = closeButtonRect(wx, wy, w);
        boolean closeHot = closeBtn.contains(mx, my);
        UiCanvas.roundRect(closeBtn.x, closeBtn.y, closeBtn.w, closeBtn.h, 5.0F,
            closeHot ? UiTheme.withAlpha(UiTheme.error(), 36) : UiTheme.card());
        UiCanvas.outline(closeBtn.x, closeBtn.y, closeBtn.w, closeBtn.h, 5.0F,
            closeHot ? UiTheme.withAlpha(UiTheme.error(), 140) : UiTheme.border(), 1.0F);
        float closeTextY = closeBtn.y + (closeBtn.h - AetherFont.height(8.5F)) / 2.0F;
        AetherFont.drawIcon(UiIcon.DISMISS, 9.0F, closeBtn.x + 7.0F, closeTextY + 0.5F,
            closeHot ? UiTheme.error() : UiTheme.textSoft());
        AetherFont.draw(8.5F, Face.MEDIUM, "Close", closeBtn.x + 19.0F, closeTextY,
            closeHot ? UiTheme.text() : UiTheme.textSoft());

        Rect settingsBtn = settingsButtonRect(wx, wy, w);
        boolean settingsActive = visibleSection() == GuiSection.SETTINGS;
        boolean settingsHot = settingsBtn.contains(mx, my);
        UiCanvas.roundRect(settingsBtn.x, settingsBtn.y, settingsBtn.w, settingsBtn.h, 5.0F,
            settingsActive || settingsHot ? UiTheme.cardHover() : UiTheme.card());
        UiCanvas.outline(settingsBtn.x, settingsBtn.y, settingsBtn.w, settingsBtn.h, 5.0F,
            settingsActive ? UiTheme.withAlpha(UiTheme.accent(), 160) : UiTheme.border(), 1.0F);
        float setTextY = settingsBtn.y + (settingsBtn.h - AetherFont.height(8.5F)) / 2.0F;
        AetherFont.drawIcon(UiIcon.SETTINGS, 9.0F, settingsBtn.x + 7.0F, setTextY + 0.5F,
            settingsActive ? UiTheme.accent() : UiTheme.textSoft());
        AetherFont.draw(8.5F, Face.MEDIUM, "Settings", settingsBtn.x + 19.0F, setTextY,
            settingsActive ? UiTheme.text() : UiTheme.textSoft());
    }

    private void drawSidebar(float sx, float sy, float sh, float mx, float my) {
        UiCanvas.scissor(sx, sy, SIDEBAR_W - 1.0F, sh);
        try {
            float x = sx + SIDEBAR_PAD_X;
            float rowW = SIDEBAR_W - SIDEBAR_PAD_X * 2.0F;
            float y = sy + 12.0F;

            // WORKSPACE section
            AetherFont.draw(7.5F, Face.SEMIBOLD, "WORKSPACE", x + 6.0F, y, UiTheme.textFaint());
            y += 14.0F;

            GuiSection activeSection = visibleSection();
            ModsCategory modsCat = category(ModsCategory.class);
            ModuleCategory activeModCat = (activeSection == GuiSection.MODULES && modsCat != null)
                ? modsCat.selectedCategory() : null;

            y = drawSidebarItem(x, y, rowW, UiIcon.MODULES, "Modules", null,
                activeSection == GuiSection.MODULES && activeModCat == null, mx, my);
            y = drawSidebarItem(x, y, rowW, UiIcon.EDIT_HUD, "HUD Editor", null,
                false, mx, my);
            y = drawSidebarItem(x, y, rowW, UiIcon.COSMETICS, "Cosmetics", null,
                activeSection == GuiSection.COSMETICS, mx, my);
            y = drawSidebarItem(x, y, rowW, UiIcon.PROFILES, "Profiles", null,
                activeSection == GuiSection.PROFILES, mx, my);
            y = drawSidebarItem(x, y, rowW, UiIcon.APPEARANCE, "Appearance", null,
                activeSection == GuiSection.APPEARANCE, mx, my);

            // Divider
            y += 6.0F;
            UiCanvas.roundRect(x + 4.0F, y, rowW - 8.0F, 1.0F, 0.0F, UiTheme.border());
            y += 10.0F;

            // CATEGORIES section
            AetherFont.draw(7.5F, Face.SEMIBOLD, "CATEGORIES", x + 6.0F, y, UiTheme.textFaint());
            y += 14.0F;

            y = drawSidebarItem(x, y, rowW, UiIcon.MODULES, "All modules",
                String.valueOf(cachedTotalModules),
                activeSection == GuiSection.MODULES && activeModCat == null, mx, my);

            if (cachedCategories != null) {
                for (int i = 0; i < cachedCategories.size(); i++) {
                    ModuleCategory cat = cachedCategories.get(i);
                    y = drawSidebarItem(x, y, rowW, UiIcon.forCategory(cat), cat.label(),
                        String.valueOf(cachedCategoryCounts[i]),
                        activeSection == GuiSection.MODULES && activeModCat == cat, mx, my);
                }
            }
        } finally {
            UiCanvas.clearScissor();
        }
    }

    private float drawSidebarItem(float x, float y, float w, char icon, String label, String badge,
                                  boolean selected, float mx, float my) {
        boolean hot = mx >= x && mx < x + w && my >= y && my < y + SIDEBAR_ROW_H;
        if (selected) {
            UiCanvas.roundRect(x, y, w, SIDEBAR_ROW_H, 5.0F,
                UiTheme.withAlpha(UiTheme.cardHover(), 220));
            UiCanvas.roundRect(x, y + 4.0F, 2.5F, SIDEBAR_ROW_H - 8.0F, 1.25F, UiTheme.accent());
        } else if (hot) {
            UiCanvas.roundRect(x, y, w, SIDEBAR_ROW_H, 5.0F,
                UiTheme.withAlpha(UiTheme.card(), 180));
        }

        float iconY = y + (SIDEBAR_ROW_H - AetherFont.height(10.0F)) / 2.0F + 0.5F;
        int iconColor = selected ? UiTheme.accent() : hot ? UiTheme.text() : UiTheme.textFaint();
        AetherFont.drawIcon(icon, 10.0F, x + 8.0F, iconY, iconColor);

        float textY = y + (SIDEBAR_ROW_H - AetherFont.height(9.0F)) / 2.0F;
        int textColor = selected ? UiTheme.text() : hot ? UiTheme.text() : UiTheme.textSoft();
        AetherFont.draw(9.0F, Face.MEDIUM, label, x + 24.0F, textY, textColor);

        if (badge != null) {
            float badgeY = y + (SIDEBAR_ROW_H - AetherFont.height(7.5F)) / 2.0F;
            AetherFont.drawRight(7.5F, Face.REGULAR, badge, x + w - 7.0F, badgeY,
                selected ? UiTheme.textSoft() : UiTheme.textFaint());
        }
        return y + SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;
    }

    private void drawFooter(float wx, float fy, float w) {
        float textY = fy + (FOOTER_H - AetherFont.height(8.0F)) / 2.0F;
        AetherFont.draw(8.0F, Face.REGULAR, "Aether · 1.8.9", wx + 14.0F, textY, UiTheme.textFaint());

        String status = active().footerStatus();
        if (status != null && !status.isEmpty()) {
            AetherFont.draw(8.0F, Face.REGULAR, status, wx + SIDEBAR_W + 14.0F, textY, UiTheme.textFaint());
        }
        AetherFont.drawRight(8.0F, Face.REGULAR, "ESC to close", wx + w - 14.0F, textY, UiTheme.textFaint());
    }

    private static Rect closeButtonRect(float wx, float wy, float w) {
        return new Rect(wx + w - 62.0F, wy + 8.0F, 50.0F, 20.0F);
    }

    private static Rect settingsButtonRect(float wx, float wy, float w) {
        return new Rect(wx + w - 128.0F, wy + 8.0F, 60.0F, 20.0F);
    }

    /* ── input ──────────────────────────────────────────────────────────── */

    @Override
    protected void mouseClicked(int rawX, int rawY, int button) throws IOException {
        double mx = UiScale.menuFromGui(rawX);
        double my = UiScale.menuFromGui(rawY);

        if (palette != null && palette.isOpen()) {
            palette.click(mx, my, button);
            return;
        }

        float wx = windowX();
        float wy = windowY();
        float w = windowW();
        float h = windowH();

        // Click outside the window closes
        if (mx < wx - 5.0F || mx > wx + w + 5.0F || my < wy - 5.0F || my > wy + h + 5.0F) {
            close();
            return;
        }

        // Top bar buttons
        if (button == 0) {
            if (closeButtonRect(wx, wy, w).contains(mx, my)) {
                close();
                return;
            }
            if (settingsButtonRect(wx, wy, w).contains(mx, my)) {
                showCategory(indexOf(GuiSection.SETTINGS));
                return;
            }
        }

        // Sidebar items
        if (button == 0 && mx >= wx && mx < wx + SIDEBAR_W && my >= wy + HEADER_H && my < wy + h - FOOTER_H) {
            if (clickSidebar(wx, wy + HEADER_H, mx, my)) {
                return;
            }
        }

        // Header extras
        if (active().clickHeaderExtras(mx, my, button)) {
            return;
        }

        // Content
        if (active().insideContent(mx, my)) {
            active().click(mx, my, button);
        }
    }

    private boolean clickSidebar(float sx, float sy, double mx, double my) {
        float x = sx + SIDEBAR_PAD_X;
        float rowW = SIDEBAR_W - SIDEBAR_PAD_X * 2.0F;
        float y = sy + 12.0F + 14.0F; // after WORKSPACE header

        if (hitRow(x, y, rowW, mx, my)) {
            showCategory(indexOf(GuiSection.MODULES));
            ModsCategory mods = category(ModsCategory.class);
            if (mods != null) mods.focusCategory(null);
            return true;
        }
        y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;

        if (hitRow(x, y, rowW, mx, my)) {
            saveQuietly();
            dev.aether.gui.AetherGui.openHudEditor(client);
            return true;
        }
        y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;

        if (hitRow(x, y, rowW, mx, my)) {
            showCategory(indexOf(GuiSection.COSMETICS));
            return true;
        }
        y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;

        if (hitRow(x, y, rowW, mx, my)) {
            showCategory(indexOf(GuiSection.PROFILES));
            return true;
        }
        y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;

        if (hitRow(x, y, rowW, mx, my)) {
            showCategory(indexOf(GuiSection.APPEARANCE));
            return true;
        }
        y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;

        // Divider + CATEGORIES header
        y += 6.0F + 10.0F + 14.0F;

        if (hitRow(x, y, rowW, mx, my)) {
            focusCategory(null);
            return true;
        }
        y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;

        if (cachedCategories != null) {
            for (int i = 0; i < cachedCategories.size(); i++) {
                if (hitRow(x, y, rowW, mx, my)) {
                    focusCategory(cachedCategories.get(i));
                    return true;
                }
                y += SIDEBAR_ROW_H + SIDEBAR_ROW_GAP;
            }
        }
        return false;
    }

    private static boolean hitRow(float x, float y, float w, double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + SIDEBAR_ROW_H;
    }

    @Override
    protected void mouseReleased(int rawX, int rawY, int button) {
        active().release(UiScale.menuFromGui(rawX), UiScale.menuFromGui(rawY), button);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = McWheel.delta();
        if (wheel != 0) {
            int delta = -wheel / 24;
            if (delta == 0) {
                delta = wheel > 0 ? 1 : -1;
            }
            if (palette != null && palette.isOpen()) {
                palette.onWheel(delta);
                return;
            }
            active().onWheel(lastMouseX, lastMouseY, delta);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_K
            && (Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL))) {
            if (palette != null) {
                palette.toggle();
            }
            return;
        }
        if (palette != null && palette.isOpen()) {
            palette.key(typedChar, keyCode);
            return;
        }
        if (keyCode == 1) { // ESC
            if (active().stepBack()) {
                return;
            }
            close();
            return;
        }
        if (active().keyHeaderExtras(typedChar, keyCode)) {
            return;
        }
        if (active().key(typedChar, keyCode)) {
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    private void close() {
        saveQuietly();
        Mc189CompatFacade.display(parent);
    }

    private void saveQuietly() {
        try {
            client.save();
        } catch (Exception ignored) {
        }
    }

    private static final class McWheel {
        static int delta() {
            return org.lwjgl.input.Mouse.getEventDWheel();
        }
    }

    private static final class Mc189CompatFacade {
        static void display(GuiScreen screen) {
            dev.aether.forge189.Mc189Compat.displayGuiScreen(screen);
        }
    }
}
