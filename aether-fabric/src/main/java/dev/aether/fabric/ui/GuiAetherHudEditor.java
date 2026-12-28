package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.fabric.ui.AetherHud.HudBounds;
import dev.aether.fabric.ui.HudLayoutEngine.ElementSnapshot;
import dev.aether.fabric.ui.HudLayoutEngine.HistoryStack;
import dev.aether.fabric.ui.HudLayoutEngine.HistoryTransaction;
import dev.aether.fabric.ui.HudLayoutEngine.SnapResult;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.module.setting.Setting;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Cloud Client-inspired HUD Editor for Aether Fabric:
 * clean canvas with centered "Open Mods" action, independent X/Y magnetic snapping,
 * alignment guides, mouse-wheel scaling (50%-200%), Shift+Click multi-select & group drag,
 * arrow-key nudging, deterministic sample previews, and single-transaction undo/redo history.
 */
public final class GuiAetherHudEditor extends GuiScreen {

    private static final int C_BG_BAR = 0xEB15171C;
    private static final int C_CARD = 0xFF1C1F26;
    private static final int C_CARD_HOVER = 0xFF252932;
    private static final int C_BORDER = 0xFF2C3039;
    private static final int C_ACCENT = 0xFF6495ED;
    private static final int C_TEXT = 0xFFF0F2F5;
    private static final int C_TEXT_SEC = 0xFF9298A5;

    private final GuiScreen parent;
    private final List<HudTextModule> hudModules = new ArrayList<HudTextModule>();
    private final Set<HudTextModule> selected = new LinkedHashSet<HudTextModule>();
    private final Map<HudTextModule, int[]> dragStartScreen = new LinkedHashMap<HudTextModule, int[]>();
    private final HistoryStack history = new HistoryStack();

    private HudTextModule primarySelected;
    private HudTextModule dragging;
    private int dragMouseStartX;
    private int dragMouseStartY;
    private Map<String, ElementSnapshot> dragBefore;

    private boolean showDisabled;
    private boolean snapEnabled = false;
    private boolean guideXActive;
    private float guideXPos;
    private boolean guideYActive;
    private float guideYPos;

    private HudTextModule initialFocus;

    public GuiAetherHudEditor(GuiScreen parent) {
        this(parent, null);
    }

    public GuiAetherHudEditor(GuiScreen parent, HudTextModule focusModule) {
        this.parent = parent;
        this.initialFocus = focusModule;
    }

    @Override
    public void initGui() {
        hudModules.clear();
        for (AbstractModule module : AbstractModule.modules()) {
            if (module instanceof HudTextModule) {
                hudModules.add((HudTextModule) module);
            }
        }
        selected.retainAll(hudModules);
        if (initialFocus != null && hudModules.contains(initialFocus)) {
            selected.clear();
            selected.add(initialFocus);
            primarySelected = initialFocus;
            initialFocus = null;
        } else if (primarySelected != null && !hudModules.contains(primarySelected)) {
            primarySelected = null;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        Gui.drawRect(0, 0, width, height, mc.theWorld != null ? 0x55000000 : 0xFF0A0C10);

        fontRendererObj.drawStringWithShadow(snapEnabled ? "G: Snap on  •  Alt: bypass" : "G: Snap off",
                6, 6, snapEnabled ? C_ACCENT : C_TEXT_SEC);
        // Alignment guide lines (drawn only while actively snapped)
        if (guideXActive) {
            int gx = Math.round(guideXPos);
            Gui.drawRect(gx, 0, gx + 1, height, 0xCC6495ED);
        }
        if (guideYActive) {
            int gy = Math.round(guideYPos);
            Gui.drawRect(0, gy, width, gy + 1, 0xCC6495ED);
        }

        ScaledResolution res = new ScaledResolution(mc);
        for (HudTextModule hud : hudModules) {
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, true);
            if (b == null) continue;
            boolean isSel = selected.contains(hud);
            boolean isHov = b.contains(mouseX, mouseY);
            int border = isSel ? C_ACCENT
                : isHov ? 0xAA6495ED
                : hud.isEnabled() ? 0x66383D46
                : 0x66EF6464;
            drawBoxOutline(b.x - 1, b.y - 1, b.width + 2, b.height + 2, border);
            if (!hud.isEnabled()) {
                Gui.drawRect(b.x - 1, b.y - 1, b.x + b.width + 1, b.y + b.height + 1, 0x44101216);
            }
            if (isSel || isHov) {
                int scalePct = HudLayoutEngine.clampScalePercent(hud.intValue("scalePercent", 100));
                String tag = hud.metadata().name() + " (" + scalePct + "%)";
                int tagY = b.y >= 14 ? b.y - 11 : b.y + b.height + 3;
                fontRendererObj.drawStringWithShadow(tag, b.x, tagY, isSel ? C_ACCENT : C_TEXT_SEC);
            }
        }

        if (primarySelected != null) {
            drawSelectionBar(mouseX, mouseY);
        }
    }

    private void drawSelectionBar(int mouseX, int mouseY) {
        int barW = 392;
        int barH = 34;
        int bx = (width - barW) / 2;
        int by = height - 42;
        drawBeveledBox(bx, by, barW, barH, 0xF215171C, C_BORDER);

        boolean enabled = primarySelected.isEnabled();
        String title = selected.size() > 1
            ? selected.size() + " elements selected"
            : fontRendererObj.trimStringToWidth(primarySelected.metadata().name(), 132);
        fontRendererObj.drawStringWithShadow(title, bx + 12, by + 13, C_TEXT);

        // Toggle pill matching AetherModsScreen ON/OFF style
        int togX = bx + 154;
        int togY = by + 7;
        drawTogglePill(togX, togY, 74, 20, enabled, mouseX, mouseY);
        drawPill(bx + 234, by + 7, 72, 20, "Settings", false, mouseX, mouseY);
        drawPill(bx + 312, by + 7, 68, 20, "Reset", false, mouseX, mouseY);
    }

    private void drawTogglePill(int x, int y, int w, int h, boolean enabled, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        drawBeveledBox(x, y, w, h, hover ? C_CARD_HOVER : C_CARD, enabled ? C_ACCENT : C_BORDER);
        int dotColor = enabled ? C_ACCENT : 0xFF383D46;
        Gui.drawRect(x + 7, y + 6, x + 15, y + 14, dotColor);
        String label = enabled ? "ON" : "OFF";
        fontRendererObj.drawStringWithShadow(label, x + 22, y + 6, enabled ? C_ACCENT : C_TEXT_SEC);
    }

    private void drawPill(int x, int y, int w, int h, String label, boolean accent, int mouseX, int mouseY) {
        boolean hover = mouseX >= x && mouseX <= x + w && mouseY >= y && mouseY <= y + h;
        drawBeveledBox(x, y, w, h, hover ? C_CARD_HOVER : C_CARD, accent ? C_ACCENT : C_BORDER);
        int tw = fontRendererObj.getStringWidth(label);
        fontRendererObj.drawStringWithShadow(label, x + (w - tw) / 2, y + (h - 8) / 2,
            accent ? C_ACCENT : C_TEXT_SEC);
    }

    private static void drawBeveledBox(int x, int y, int w, int h, int fill, int border) {
        Gui.drawRect(x + 1, y + 1, x + w - 1, y + h - 1, fill);
        Gui.drawRect(x + 1, y, x + w - 1, y + 1, border);
        Gui.drawRect(x + 1, y + h - 1, x + w - 1, y + h, border);
        Gui.drawRect(x, y + 1, x + 1, y + h - 1, border);
        Gui.drawRect(x + w - 1, y + 1, x + w, y + h - 1, border);
    }

    private static void drawBoxOutline(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        // Bottom selection bar
        if (primarySelected != null && button == 0) {
            int selBx = (width - 392) / 2;
            int selBy = height - 42;
            if (mouseY >= selBy + 7 && mouseY <= selBy + 27) {
                if (mouseX >= selBx + 154 && mouseX <= selBx + 228) {
                    Map<String, ElementSnapshot> before = captureSnapshot();
                    for (HudTextModule hud : selected) hud.toggle();
                    history.record(before, captureSnapshot());
                    FabricModuleConfig.changed();
                    return;
                }
                if (mouseX >= selBx + 234 && mouseX <= selBx + 306) {
                    mc.displayGuiScreen(new AetherModsScreen(this, primarySelected));
                    return;
                }
                if (mouseX >= selBx + 312 && mouseX <= selBx + 380) {
                    Map<String, ElementSnapshot> before = captureSnapshot();
                    for (HudTextModule hud : selected) resetElement(hud);
                    history.record(before, captureSnapshot());
                    FabricModuleConfig.changed();
                    return;
                }
            }
        }

        // HUD elements hit-testing (top-most first)
        ScaledResolution res = new ScaledResolution(mc);
        for (int i = hudModules.size() - 1; i >= 0; i--) {
            HudTextModule hud = hudModules.get(i);
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, false);
            if (b != null && b.contains(mouseX, mouseY)) {
                if (button == 1) {
                    Map<String, ElementSnapshot> before = captureSnapshot();
                    hud.toggle();
                    history.record(before, captureSnapshot());
                    FabricModuleConfig.changed();
                    return;
                }
                if (button == 0) {
                    if (isShiftKeyDown()) {
                        if (selected.contains(hud)) {
                            selected.remove(hud);
                            primarySelected = selected.isEmpty() ? null : selected.iterator().next();
                        } else {
                            selected.add(hud);
                            primarySelected = hud;
                        }
                        return;
                    }
                    if (!selected.contains(hud)) {
                        selected.clear();
                        selected.add(hud);
                    }
                    primarySelected = hud;
                    dragging = hud;
                    dragMouseStartX = mouseX;
                    dragMouseStartY = mouseY;
                    dragStartScreen.clear();
                    for (HudTextModule s : selected) {
                        HudBounds sb = AetherHud.measureAndDraw(mc, s, res, fontRendererObj, true, false);
                        if (sb != null) {
                            dragStartScreen.put(s, new int[]{sb.x, sb.y, sb.width, sb.height});
                        }
                    }
                    dragBefore = captureSnapshot();
                }
                return;
            }
        }

        selected.clear();
        primarySelected = null;
    }

    @Override
    protected void mouseClickMove(int mouseX, int mouseY, int button, long elapsedTime) {
        if (button != 0 || dragging == null || !dragStartScreen.containsKey(dragging)) return;
        ScaledResolution res = new ScaledResolution(mc);
        int sw = Math.max(1, res.getScaledWidth());
        int sh = Math.max(1, res.getScaledHeight());

        int deltaX = mouseX - dragMouseStartX;
        int deltaY = mouseY - dragMouseStartY;
        int[] primaryOrigin = dragStartScreen.get(dragging);
        float proposedX = primaryOrigin[0] + deltaX;
        float proposedY = primaryOrigin[1] + deltaY;

        guideXActive = false;
        guideYActive = false;
        boolean bypassSnap = isCtrlKeyDown() || Keyboard.isKeyDown(Keyboard.KEY_LMENU) || Keyboard.isKeyDown(Keyboard.KEY_RMENU);
        if (snapEnabled && !bypassSnap) {
            List<float[]> others = new ArrayList<float[]>();
            for (HudTextModule hud : hudModules) {
                if ((!hud.isEnabled() && !showDisabled) || selected.contains(hud)) continue;
                HudBounds ob = AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, false);
                if (ob != null) {
                    others.add(new float[]{ob.x, ob.y, ob.width, ob.height});
                }
            }
            SnapResult snap = HudLayoutEngine.snap(
                new float[]{proposedX, proposedY, primaryOrigin[2], primaryOrigin[3]},
                others, sw, sh, HudLayoutEngine.DEFAULT_MARGIN, HudLayoutEngine.DEFAULT_SNAP_THRESHOLD);
            proposedX += snap.dx;
            proposedY += snap.dy;
            guideXActive = snap.snappedX;
            guideXPos = snap.guideX;
            guideYActive = snap.snappedY;
            guideYPos = snap.guideY;
        }

        int finalDx = Math.round(proposedX - primaryOrigin[0]);
        int finalDy = Math.round(proposedY - primaryOrigin[1]);
        for (Map.Entry<HudTextModule, int[]> entry : dragStartScreen.entrySet()) {
            int[] orig = entry.getValue();
            int nx = Math.max(0, Math.min(sw - orig[2], orig[0] + finalDx));
            int ny = Math.max(0, Math.min(sh - orig[3], orig[1] + finalDy));
            setIntSetting(entry.getKey(), "xFine", Math.max(0, Math.min(10000, Math.round(nx * 10000.0F / sw))));
            setIntSetting(entry.getKey(), "yFine", Math.max(0, Math.min(10000, Math.round(ny * 10000.0F / sh))));
            setIntSetting(entry.getKey(), "xPercent", Math.max(0, Math.min(100, Math.round(nx * 100.0F / sw))));
            setIntSetting(entry.getKey(), "yPercent", Math.max(0, Math.min(100, Math.round(ny * 100.0F / sh))));
        }
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        if (dragging != null) {
            if (dragBefore != null) {
                history.record(dragBefore, captureSnapshot());
                dragBefore = null;
            }
            FabricModuleConfig.changed();
        }
        dragging = null;
        dragStartScreen.clear();
        guideXActive = false;
        guideYActive = false;
    }

    @Override
    public void handleMouseInput() {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel == 0) return;

        int mx = Mouse.getEventX() * width / Math.max(1, mc.displayWidth);
        int my = height - Mouse.getEventY() * height / Math.max(1, mc.displayHeight) - 1;
        ScaledResolution res = new ScaledResolution(mc);
        HudTextModule target = null;
        for (int i = hudModules.size() - 1; i >= 0; i--) {
            HudTextModule hud = hudModules.get(i);
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, false);
            if (b != null && b.contains(mx, my)) {
                target = hud;
                break;
            }
        }
        List<HudTextModule> toScale = new ArrayList<HudTextModule>();
        if (target != null && selected.contains(target)) {
            toScale.addAll(selected);
        } else if (target != null) {
            toScale.add(target);
        } else if (!selected.isEmpty()) {
            toScale.addAll(selected);
        }
        if (toScale.isEmpty()) return;

        Map<String, ElementSnapshot> before = captureSnapshot();
        for (HudTextModule hud : toScale) {
            int cur = hud.intValue("scalePercent", 100);
            int next = HudLayoutEngine.stepScalePercent(cur, wheel);
            setIntSetting(hud, "scalePercent", next);
        }
        history.record(before, captureSnapshot());
        FabricModuleConfig.changed();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_G) {
            snapEnabled = !snapEnabled;
            guideXActive = guideYActive = false;
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            if (!selected.isEmpty()) {
                selected.clear();
                primarySelected = null;
            } else {
                mc.displayGuiScreen(parent);
            }
            return;
        }
        if (isCtrlKeyDown() && keyCode == Keyboard.KEY_Z) {
            if (isShiftKeyDown()) performRedo();
            else performUndo();
            return;
        }
        if (isCtrlKeyDown() && keyCode == Keyboard.KEY_Y) {
            performRedo();
            return;
        }
        if (selected.isEmpty()) return;

        if (keyCode == Keyboard.KEY_DELETE || keyCode == Keyboard.KEY_BACK) {
            Map<String, ElementSnapshot> before = captureSnapshot();
            for (HudTextModule hud : selected) {
                if (hud.isEnabled()) hud.toggle();
            }
            history.record(before, captureSnapshot());
            FabricModuleConfig.changed();
            return;
        }

        int step = isShiftKeyDown() ? 5 : 1;
        int dx = keyCode == Keyboard.KEY_LEFT ? -step : keyCode == Keyboard.KEY_RIGHT ? step : 0;
        int dy = keyCode == Keyboard.KEY_UP ? -step : keyCode == Keyboard.KEY_DOWN ? step : 0;
        if (dx != 0 || dy != 0) {
            Map<String, ElementSnapshot> before = captureSnapshot();
            for (HudTextModule hud : selected) {
                int nx = Math.max(0, Math.min(100, hud.intValue("xPercent", 1) + dx));
                int ny = Math.max(0, Math.min(100, hud.intValue("yPercent", 2) + dy));
                setIntSetting(hud, "xFine", -1);
                setIntSetting(hud, "yFine", -1);
                setIntSetting(hud, "xPercent", nx);
                setIntSetting(hud, "yPercent", ny);
            }
            history.record(before, captureSnapshot());
            FabricModuleConfig.changed();
        }
    }

    private void performUndo() {
        HistoryTransaction tx = history.undo();
        if (tx != null) {
            applySnapshot(tx.before);
            FabricModuleConfig.changed();
        }
    }

    private void performRedo() {
        HistoryTransaction tx = history.redo();
        if (tx != null) {
            applySnapshot(tx.after);
            FabricModuleConfig.changed();
        }
    }

    private Map<String, ElementSnapshot> captureSnapshot() {
        Map<String, ElementSnapshot> map = new LinkedHashMap<String, ElementSnapshot>();
        for (HudTextModule hud : hudModules) {
            map.put(hud.metadata().id(), new ElementSnapshot(
                hud.intValue("xPercent", 1),
                hud.intValue("yPercent", 2),
                hud.intValue("scalePercent", 100),
                hud.isEnabled()));
        }
        return map;
    }

    private void applySnapshot(Map<String, ElementSnapshot> snapshot) {
        for (HudTextModule hud : hudModules) {
            ElementSnapshot s = snapshot.get(hud.metadata().id());
            if (s == null) continue;
            setIntSetting(hud, "xPercent", s.xPercent);
            setIntSetting(hud, "yPercent", s.yPercent);
            setIntSetting(hud, "scalePercent", s.scalePercent);
            if (hud.isEnabled() != s.enabled) hud.toggle();
        }
    }

    private static void resetElement(HudTextModule hud) {
        resetSetting(hud, "xPercent");
        resetSetting(hud, "yPercent");
        resetSetting(hud, "xFine");
        resetSetting(hud, "yFine");
        resetSetting(hud, "scalePercent");
    }

    private static Setting<?> findSetting(HudTextModule hud, String id) {
        for (Setting<?> s : hud.settings()) {
            if (id.equals(s.id())) return s;
        }
        return null;
    }

    private static void resetSetting(HudTextModule hud, String id) {
        Setting<?> s = findSetting(hud, id);
        if (s != null) s.reset();
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void setIntSetting(HudTextModule hud, String id, int value) {
        Setting s = findSetting(hud, id);
        if (s != null) s.setValue(value);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
