package dev.aether.fabric.ui;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Java 8 HUD editor layout engine: unified scale limits (50%-200%),
 * independent X/Y magnetic edge/center/flush snapping, and single-transaction undo/redo history.
 */
public final class HudLayoutEngine {

    public static final int MIN_SCALE_PERCENT = 50;
    public static final int MAX_SCALE_PERCENT = 200;
    public static final int SCALE_STEP_PERCENT = 10;
    public static final float DEFAULT_MARGIN = 2.0F;
    public static final float DEFAULT_SNAP_THRESHOLD = 5.0F;

    private HudLayoutEngine() {}

    public static int clampScalePercent(int scalePercent) {
        return Math.max(MIN_SCALE_PERCENT, Math.min(MAX_SCALE_PERCENT, scalePercent));
    }

    public static int stepScalePercent(int currentPercent, int wheelDelta) {
        if (wheelDelta == 0) return clampScalePercent(currentPercent);
        int dir = wheelDelta > 0 ? 1 : -1;
        return clampScalePercent(currentPercent + dir * SCALE_STEP_PERCENT);
    }

    public static final class SnapResult {
        public final float dx;
        public final float dy;
        public final boolean snappedX;
        public final float guideX;
        public final boolean snappedY;
        public final float guideY;

        public SnapResult(float dx, float dy, boolean snappedX, float guideX, boolean snappedY, float guideY) {
            this.dx = dx;
            this.dy = dy;
            this.snappedX = snappedX;
            this.guideX = guideX;
            this.snappedY = snappedY;
            this.guideY = guideY;
        }
    }

    /**
     * Evaluates X and Y snapping independently for {@code box = {x, y, w, h}} against
     * screen margins/centers and other boxes' edges/centers/flush alignments.
     */
    public static SnapResult snap(float[] box, Iterable<float[]> others,
                                  float screenWidth, float screenHeight,
                                  float margin, float threshold) {
        List<float[]> xs = new ArrayList<float[]>();
        List<float[]> ys = new ArrayList<float[]>();
        // line = {position, kind}: 0 = start/center/end, 1 = start only (flush after), 2 = end only (flush before)
        xs.add(new float[]{margin, 0});
        xs.add(new float[]{screenWidth / 2.0F, 0});
        xs.add(new float[]{screenWidth - margin, 0});
        ys.add(new float[]{margin, 0});
        ys.add(new float[]{screenHeight / 2.0F, 0});
        ys.add(new float[]{screenHeight - margin, 0});

        if (others != null) {
            for (float[] o : others) {
                if (o == null || o.length < 4) continue;
                xs.add(new float[]{o[0], 0});
                xs.add(new float[]{o[0] + o[2] / 2.0F, 0});
                xs.add(new float[]{o[0] + o[2], 0});
                xs.add(new float[]{o[0] + o[2], 1});
                xs.add(new float[]{o[0], 2});

                ys.add(new float[]{o[1], 0});
                ys.add(new float[]{o[1] + o[3] / 2.0F, 0});
                ys.add(new float[]{o[1] + o[3], 0});
                ys.add(new float[]{o[1] + o[3], 1});
                ys.add(new float[]{o[1], 2});
            }
        }

        AxisMatch mx = bestAxis(box[0], box[2], xs, threshold);
        AxisMatch my = bestAxis(box[1], box[3], ys, threshold);

        float dx = mx.delta;
        float dy = my.delta;
        float x = box[0] + dx;
        float y = box[1] + dy;
        if (x < margin) {
            dx += margin - x;
        } else if (x + box[2] > screenWidth - margin) {
            dx += screenWidth - margin - x - box[2];
        }
        if (y < margin) {
            dy += margin - y;
        } else if (y + box[3] > screenHeight - margin) {
            dy += screenHeight - margin - y - box[3];
        }
        return new SnapResult(dx, dy, mx.matched, mx.guide, my.matched, my.guide);
    }

    private static final class AxisMatch {
        final float delta;
        final boolean matched;
        final float guide;

        AxisMatch(float delta, boolean matched, float guide) {
            this.delta = delta;
            this.matched = matched;
            this.guide = guide;
        }
    }

    private static AxisMatch bestAxis(float start, float size, List<float[]> lines, float threshold) {
        float bestDelta = 0.0F;
        float bestAbs = threshold + 0.0001F;
        boolean matched = false;
        float guide = 0.0F;
        for (float[] line : lines) {
            int kind = (int) line[1];
            float[] candidates = kind == 0
                ? new float[]{start, start + size / 2.0F, start + size}
                : kind == 1
                    ? new float[]{start}
                    : new float[]{start + size};
            for (float v : candidates) {
                float d = line[0] - v;
                float abs = Math.abs(d);
                if (abs < bestAbs) {
                    bestAbs = abs;
                    bestDelta = d;
                    matched = true;
                    guide = line[0];
                }
            }
        }
        return new AxisMatch(bestDelta, matched, guide);
    }

    public static final class ElementSnapshot {
        public final int xPercent;
        public final int yPercent;
        public final int scalePercent;
        public final boolean enabled;

        public ElementSnapshot(int xPercent, int yPercent, int scalePercent, boolean enabled) {
            this.xPercent = xPercent;
            this.yPercent = yPercent;
            this.scalePercent = scalePercent;
            this.enabled = enabled;
        }

        @Override
        public boolean equals(Object obj) {
            if (this == obj) return true;
            if (!(obj instanceof ElementSnapshot)) return false;
            ElementSnapshot other = (ElementSnapshot) obj;
            return xPercent == other.xPercent && yPercent == other.yPercent
                && scalePercent == other.scalePercent && enabled == other.enabled;
        }

        @Override
        public int hashCode() {
            int r = xPercent;
            r = 31 * r + yPercent;
            r = 31 * r + scalePercent;
            r = 31 * r + (enabled ? 1 : 0);
            return r;
        }
    }

    public static final class HistoryTransaction {
        public final Map<String, ElementSnapshot> before;
        public final Map<String, ElementSnapshot> after;

        public HistoryTransaction(Map<String, ElementSnapshot> before, Map<String, ElementSnapshot> after) {
            this.before = new LinkedHashMap<String, ElementSnapshot>(before);
            this.after = new LinkedHashMap<String, ElementSnapshot>(after);
        }
    }

    /** Bounded undo/redo stack for completed HUD editor transactions. */
    public static final class HistoryStack {
        private static final int MAX_ENTRIES = 64;
        private final Deque<HistoryTransaction> undo = new ArrayDeque<HistoryTransaction>();
        private final Deque<HistoryTransaction> redo = new ArrayDeque<HistoryTransaction>();

        public void record(Map<String, ElementSnapshot> before, Map<String, ElementSnapshot> after) {
            if (before == null || after == null || before.equals(after)) return;
            if (undo.size() >= MAX_ENTRIES) undo.removeLast();
            undo.push(new HistoryTransaction(before, after));
            redo.clear();
        }

        public HistoryTransaction undo() {
            if (undo.isEmpty()) return null;
            HistoryTransaction tx = undo.pop();
            redo.push(tx);
            return tx;
        }

        public HistoryTransaction redo() {
            if (redo.isEmpty()) return null;
            HistoryTransaction tx = redo.pop();
            undo.push(tx);
            return tx;
        }

        public boolean canUndo() { return !undo.isEmpty(); }
        public boolean canRedo() { return !redo.isEmpty(); }
        public void clear() { undo.clear(); redo.clear(); }
    }
}
