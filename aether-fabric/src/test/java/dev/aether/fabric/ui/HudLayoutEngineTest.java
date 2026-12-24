package dev.aether.fabric.ui;

import dev.aether.fabric.ui.HudLayoutEngine.ElementSnapshot;
import dev.aether.fabric.ui.HudLayoutEngine.HistoryStack;
import dev.aether.fabric.ui.HudLayoutEngine.HistoryTransaction;
import dev.aether.fabric.ui.HudLayoutEngine.SnapResult;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** Unit tests for HudLayoutEngine snapping, scale limits, and single-transaction history. */
public final class HudLayoutEngineTest {

    public static void main(String[] args) {
        testScaleBounds();
        testIndependentAxisSnapping();
        testFlushAndCenterSnap();
        testScreenBoundaryClamping();
        testHistoryTransactions();
        System.out.println("HudLayoutEngineTest passed");
    }

    private static void testScaleBounds() {
        assertEq(50, HudLayoutEngine.clampScalePercent(10), "min scale clamp");
        assertEq(200, HudLayoutEngine.clampScalePercent(350), "max scale clamp");
        assertEq(110, HudLayoutEngine.stepScalePercent(100, 120), "wheel up steps +10%");
        assertEq(90, HudLayoutEngine.stepScalePercent(100, -120), "wheel down steps -10%");
        assertEq(200, HudLayoutEngine.stepScalePercent(200, 120), "wheel up clamped at 200%");
        assertEq(50, HudLayoutEngine.stepScalePercent(50, -120), "wheel down clamped at 50%");
    }

    private static void testIndependentAxisSnapping() {
        // Screen 1000x500, box 100x20 near X center (450 -> center 500) and Y=80 (no snap)
        SnapResult res = HudLayoutEngine.snap(
            new float[]{448.0F, 80.0F, 100.0F, 20.0F},
            Collections.<float[]>emptyList(),
            1000.0F, 500.0F, 2.0F, 5.0F);
        assertTrue(res.snappedX, "X should snap to screen center");
        assertEq(500.0F, res.guideX, "guideX should be screen center");
        assertEq(2.0F, res.dx, "dx should center box at 450");
        assertTrue(!res.snappedY, "Y should not snap");
        assertEq(0.0F, res.dy, "dy should remain 0");
    }

    private static void testFlushAndCenterSnap() {
        float[] other = new float[]{100.0F, 40.0F, 80.0F, 20.0F};
        // Dragging box just right of other's right edge (180) at x=183, y=42
        SnapResult res = HudLayoutEngine.snap(
            new float[]{183.0F, 42.0F, 60.0F, 20.0F},
            Collections.singletonList(other),
            1000.0F, 500.0F, 2.0F, 5.0F);
        assertTrue(res.snappedX, "X should snap flush to other right edge");
        assertEq(180.0F, res.guideX, "guideX flush edge");
        assertEq(-3.0F, res.dx, "dx flush correction");
        assertTrue(res.snappedY, "Y should snap to other top edge");
        assertEq(40.0F, res.guideY, "guideY top edge");
        assertEq(-2.0F, res.dy, "dy top correction");
    }

    private static void testScreenBoundaryClamping() {
        SnapResult res = HudLayoutEngine.snap(
            new float[]{-20.0F, 495.0F, 100.0F, 20.0F},
            Collections.<float[]>emptyList(),
            1000.0F, 500.0F, 2.0F, 5.0F);
        assertEq(22.0F, res.dx, "left clamp to margin 2");
        assertEq(-17.0F, res.dy, "bottom clamp to 500 - 2 - 20 = 478");
    }

    private static void testHistoryTransactions() {
        HistoryStack stack = new HistoryStack();
        Map<String, ElementSnapshot> a = new LinkedHashMap<String, ElementSnapshot>();
        a.put("hud_fps", new ElementSnapshot(1, 2, 100, true));
        Map<String, ElementSnapshot> b = new LinkedHashMap<String, ElementSnapshot>();
        b.put("hud_fps", new ElementSnapshot(10, 20, 120, true));

        stack.record(a, a);
        assertTrue(!stack.canUndo(), "no-op transaction must not be recorded");

        stack.record(a, b);
        assertTrue(stack.canUndo(), "recorded transaction can undo");
        HistoryTransaction undone = stack.undo();
        assertEq(1, undone.before.get("hud_fps").xPercent, "undo restores xPercent");
        assertTrue(stack.canRedo(), "undone transaction can redo");
        HistoryTransaction redone = stack.redo();
        assertEq(120, redone.after.get("hud_fps").scalePercent, "redo restores scalePercent");
    }

    private static void assertEq(int expected, int actual, String msg) {
        if (expected != actual) throw new AssertionError(msg + ": expected " + expected + " got " + actual);
    }

    private static void assertEq(float expected, float actual, String msg) {
        if (Math.abs(expected - actual) > 0.001F) throw new AssertionError(msg + ": expected " + expected + " got " + actual);
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
