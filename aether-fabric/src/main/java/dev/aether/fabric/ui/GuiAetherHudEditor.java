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

    private static final int C_ACCENT = 0xFF6495ED;
    private static final int C_WHITE = 0xFFFFFFFF;
    private static final int C_WHITE_IDLE = 0xAAFFFFFF;
    private static final int C_TEXT_SEC = 0xFF9298A5;
    private static final int HANDLE_HALF = 2;

    private enum ResizeCorner {
        NONE, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT
    }

    private final GuiScreen parent;
    private final List<HudTextModule> hudModules = new ArrayList<HudTextModule>();
    private final Set<HudTextModule> selected = new LinkedHashSet<HudTextModule>();
    private final Map<HudTextModule, int[]> dragStartScreen = new LinkedHashMap<HudTextModule, int[]>();
    private final HistoryStack history = new HistoryStack();

    private HudTextModule primarySelected;
    private HudTextModule dragging;
    private HudTextModule resizing;
    private ResizeCorner resizeCorner = ResizeCorner.NONE;
    private int resizeStartScale = 100;
    private int[] resizeStartBox;
    private int dragMouseStartX;
    private int dragMouseStartY;
    private long lastClickTimeMs;
    private HudTextModule lastClickedHud;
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

        ScaledResolution res = new ScaledResolution(mc);
        for (HudTextModule hud : hudModules) {
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, true);
            if (b == null) continue;
            int bx = b.x - 1;
            int by = b.y - 1;
            int bw = b.width + 2;
            int bh = b.height + 2;
            boolean isSel = selected.contains(hud);
            boolean isHov = containsBox(bx, by, bw, bh, mouseX, mouseY)
                || hitTestCorner(bx, by, bw, bh, mouseX, mouseY) != ResizeCorner.NONE;
            int border = (isSel || isHov) ? C_WHITE : C_WHITE_IDLE;
            drawBoxOutline(bx, by, bw, bh, border);
            drawCornerHandles(bx, by, bw, bh, hud, isSel || isHov, mouseX, mouseY);
            if (!hud.isEnabled()) {
                Gui.drawRect(bx, by, bx + bw, by + bh, 0x44101216);
            }
        }
    }

    private void drawCornerHandles(int bx, int by, int bw, int bh, HudTextModule hud,
                                   boolean emphasized, int mouseX, int mouseY) {
        ResizeCorner hovCorner = hitTestCorner(bx, by, bw, bh, mouseX, mouseY);
        ResizeCorner activeCorner = (resizing == hud) ? resizeCorner : ResizeCorner.NONE;
        drawHandleSquare(bx, by, emphasized, activeCorner == ResizeCorner.TOP_LEFT || hovCorner == ResizeCorner.TOP_LEFT);
        drawHandleSquare(bx + bw, by, emphasized, activeCorner == ResizeCorner.TOP_RIGHT || hovCorner == ResizeCorner.TOP_RIGHT);
        drawHandleSquare(bx, by + bh, emphasized, activeCorner == ResizeCorner.BOTTOM_LEFT || hovCorner == ResizeCorner.BOTTOM_LEFT);
        drawHandleSquare(bx + bw, by + bh, emphasized, activeCorner == ResizeCorner.BOTTOM_RIGHT || hovCorner == ResizeCorner.BOTTOM_RIGHT);
    }

    private static void drawHandleSquare(int cx, int cy, boolean emphasized, boolean active) {
        int left = cx - HANDLE_HALF;
        int top = cy - HANDLE_HALF;
        int right = cx + HANDLE_HALF + 1;
        int bottom = cy + HANDLE_HALF + 1;
        Gui.drawRect(left - 1, top - 1, right + 1, bottom + 1, 0x99000000);
        int fill = active ? AetherTheme.current().accent : (emphasized ? C_WHITE : 0xDDFFFFFF);
        Gui.drawRect(left, top, right, bottom, fill);
    }

    private static boolean containsBox(int bx, int by, int bw, int bh, int mx, int my) {
        return mx >= bx - 2 && mx <= bx + bw + 2 && my >= by - 2 && my <= by + bh + 2;
    }

    private static ResizeCorner hitTestCorner(int bx, int by, int bw, int bh, int mx, int my) {
        if (Math.abs(mx - bx) <= 4 && Math.abs(my - by) <= 4) return ResizeCorner.TOP_LEFT;
        if (Math.abs(mx - (bx + bw)) <= 4 && Math.abs(my - by) <= 4) return ResizeCorner.TOP_RIGHT;
        if (Math.abs(mx - bx) <= 4 && Math.abs(my - (by + bh)) <= 4) return ResizeCorner.BOTTOM_LEFT;
        if (Math.abs(mx - (bx + bw)) <= 4 && Math.abs(my - (by + bh)) <= 4) return ResizeCorner.BOTTOM_RIGHT;
        return ResizeCorner.NONE;
    }

    private static void drawBoxOutline(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) {
        // HUD elements hit-testing (top-most first)
        ScaledResolution res = new ScaledResolution(mc);
        for (int i = hudModules.size() - 1; i >= 0; i--) {
            HudTextModule hud = hudModules.get(i);
            if (!hud.isEnabled() && !showDisabled) continue;
            HudBounds b = AetherHud.measureAndDraw(mc, hud, res, fontRendererObj, true, false);
            if (b == null) continue;
            int bx = b.x - 1;
            int by = b.y - 1;
            int bw = b.width + 2;
            int bh = b.height + 2;
            ResizeCorner corner = hitTestCorner(bx, by, bw, bh, mouseX, mouseY);
            boolean hitBody = containsBox(bx, by, bw, bh, mouseX, mouseY);
            if (corner != ResizeCorner.NONE || hitBody) {
                if (button == 1) {
                    Map<String, ElementSnapshot> before = captureSnapshot();
                    hud.toggle();
                    history.record(before, captureSnapshot());
                    FabricModuleConfig.changed();
                    return;
                }
                if (button == 2) {
                    mc.displayGuiScreen(new AetherModsScreen(this, hud));
                    return;
                }
                if (button == 0) {
                    if (corner != ResizeCorner.NONE) {
                        lastClickTimeMs = 0L;
                        lastClickedHud = null;
                        selected.clear();
                        selected.add(hud);
                        primarySelected = hud;
                        resizing = hud;
                        resizeCorner = corner;
                        resizeStartScale = HudLayoutEngine.clampScalePercent(hud.intValue("scalePercent", 100));
                        resizeStartBox = new int[]{b.x, b.y, b.width, b.height};
                        dragMouseStartX = mouseX;
                        dragMouseStartY = mouseY;
                        dragBefore = captureSnapshot();
                        return;
                    }
                    long now = System.currentTimeMillis();
                    if (!isShiftKeyDown() && hud == lastClickedHud && (now - lastClickTimeMs) < 320L) {
                        lastClickTimeMs = 0L;
                        lastClickedHud = null;
                        dragging = null;
                        mc.displayGuiScreen(new AetherModsScreen(this, hud));
                        return;
                    }
                    lastClickTimeMs = now;
                    lastClickedHud = hud;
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
        if (button != 0) return;
        ScaledResolution res = new ScaledResolution(mc);
        int sw = Math.max(1, res.getScaledWidth());
        int sh = Math.max(1, res.getScaledHeight());

        if (resizing != null && resizeStartBox != null && resizeCorner != ResizeCorner.NONE) {
            int deltaX = mouseX - dragMouseStartX;
            int deltaY = mouseY - dragMouseStartY;
            int origX = resizeStartBox[0];
            int origY = resizeStartBox[1];
            int origW = Math.max(4, resizeStartBox[2]);
            int origH = Math.max(4, resizeStartBox[3]);

            int signedDx = (resizeCorner == ResizeCorner.TOP_RIGHT || resizeCorner == ResizeCorner.BOTTOM_RIGHT) ? deltaX : -deltaX;
            int signedDy = (resizeCorner == ResizeCorner.BOTTOM_LEFT || resizeCorner == ResizeCorner.BOTTOM_RIGHT) ? deltaY : -deltaY;

            float ratioX = Math.max(4, origW + signedDx) / (float) origW;
            float ratioY = Math.max(4, origH + signedDy) / (float) origH;
            float ratio = (Math.abs(signedDx) >= Math.abs(signedDy)) ? ratioX : ratioY;
            int nextScale = HudLayoutEngine.clampScalePercent(Math.round(resizeStartScale * ratio));
            setIntSetting(resizing, "scalePercent", nextScale);

            float actualRatio = nextScale / (float) Math.max(1, resizeStartScale);
            int scaledW = Math.max(1, Math.round(origW * actualRatio));
            int scaledH = Math.max(1, Math.round(origH * actualRatio));
            int nx = (resizeCorner == ResizeCorner.TOP_LEFT || resizeCorner == ResizeCorner.BOTTOM_LEFT)
                ? (origX + origW - scaledW) : origX;
            int ny = (resizeCorner == ResizeCorner.TOP_LEFT || resizeCorner == ResizeCorner.TOP_RIGHT)
                ? (origY + origH - scaledH) : origY;
            nx = Math.max(0, Math.min(Math.max(0, sw - scaledW), nx));
            ny = Math.max(0, Math.min(Math.max(0, sh - scaledH), ny));
            setIntSetting(resizing, "xFine", Math.max(0, Math.min(10000, Math.round(nx * 10000.0F / sw))));
            setIntSetting(resizing, "yFine", Math.max(0, Math.min(10000, Math.round(ny * 10000.0F / sh))));
            setIntSetting(resizing, "xPercent", Math.max(0, Math.min(100, Math.round(nx * 100.0F / sw))));
            setIntSetting(resizing, "yPercent", Math.max(0, Math.min(100, Math.round(ny * 100.0F / sh))));
            return;
        }

        if (dragging == null || !dragStartScreen.containsKey(dragging)) return;

        int deltaX = mouseX - dragMouseStartX;
        int deltaY = mouseY - dragMouseStartY;
        int[] primaryOrigin = dragStartScreen.get(dragging);
        int finalDx = deltaX;
        int finalDy = deltaY;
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
        if (dragging != null || resizing != null) {
            if (dragBefore != null) {
                history.record(dragBefore, captureSnapshot());
                dragBefore = null;
            }
            FabricModuleConfig.changed();
        }
        dragging = null;
        resizing = null;
        resizeCorner = ResizeCorner.NONE;
        resizeStartBox = null;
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
