package dev.aether.hud;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Undo and redo for HUD editing.
 * <p>
 * Every editor gesture that changes geometry (a drag start, a scale change, a reset, a group
 * arrangement) calls {@link #remember(HudLayout)} first; the snapshot of what the layout was is then
 * one Undo away. Snapshots are full geometry copies rather than diffs: a layout is a few dozen small
 * values, and a diff would have to be right about every field to avoid corrupting a layout, which is
 * the wrong trade for this size of data.
 * <p>
 * The stacks are bounded, so a long editing session cannot grow without limit, and a new edit clears
 * the redo branch the way every other editor does.
 */
public final class HudHistory {

    private static final int CAPACITY = 64;

    /** One element's editable geometry. */
    public static final class Geometry {
        private final String id;
        private final int x;
        private final int y;
        private final float scale;
        private final float opacity;
        private final int layer;

        Geometry(String id, int x, int y, float scale, float opacity, int layer) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.scale = scale;
            this.opacity = opacity;
            this.layer = layer;
        }

        public String id() {
            return id;
        }

        public int x() {
            return x;
        }

        public int y() {
            return y;
        }

        public float scale() {
            return scale;
        }

        public float opacity() {
            return opacity;
        }

        public int layer() {
            return layer;
        }
    }

    /** A whole-layout state. */
    public static final class Snapshot {
        private final Map<String, Geometry> elements;

        Snapshot(Map<String, Geometry> elements) {
            this.elements = Collections.unmodifiableMap(new LinkedHashMap<String, Geometry>(elements));
        }

        public Map<String, Geometry> elements() {
            return elements;
        }

        public int size() {
            return elements.size();
        }
    }

    private final Deque<Snapshot> undoStack = new ArrayDeque<Snapshot>();
    private final Deque<Snapshot> redoStack = new ArrayDeque<Snapshot>();

    /** @return the layout's current geometry, without recording anything. */
    public static Snapshot capture(HudLayout layout) {
        Map<String, Geometry> elements = new LinkedHashMap<String, Geometry>();
        if (layout != null) {
            for (HudElement element : layout.elements()) {
                elements.put(element.id(), new Geometry(element.id(), element.x(), element.y(),
                    element.scale(), element.opacity(), element.layer()));
            }
        }
        return new Snapshot(elements);
    }

    /** Records the layout as it is now, before the caller changes it. */
    public void remember(HudLayout layout) {
        undoStack.push(capture(layout));
        while (undoStack.size() > CAPACITY) {
            undoStack.removeLast();
        }
        redoStack.clear();
    }

    /**
     * Restores the previous state.
     *
     * @return true when something was undone
     */
    public boolean undo(HudLayout layout) {
        if (undoStack.isEmpty() || layout == null) {
            return false;
        }
        Snapshot previous = undoStack.pop();
        redoStack.push(capture(layout));
        restore(layout, previous);
        return true;
    }

    /**
     * Re-applies the last undone state.
     *
     * @return true when something was redone
     */
    public boolean redo(HudLayout layout) {
        if (redoStack.isEmpty() || layout == null) {
            return false;
        }
        Snapshot next = redoStack.pop();
        undoStack.push(capture(layout));
        restore(layout, next);
        return true;
    }

    /**
     * Applies a snapshot to the live layout.
     * <p>
     * Elements that no longer exist are skipped and elements the snapshot does not mention keep
     * their place, so undoing across a reload cannot delete an element the client added since.
     *
     * @return how many elements moved
     */
    public static int restore(HudLayout layout, Snapshot snapshot) {
        int moved = 0;
        for (Geometry geometry : snapshot.elements().values()) {
            HudElement element = layout.find(geometry.id());
            if (element == null) {
                continue;
            }
            element.moveTo(geometry.x(), geometry.y());
            element.setScale(geometry.scale());
            element.setOpacity(geometry.opacity());
            element.setLayer(geometry.layer());
            moved++;
        }
        return moved;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    public boolean canRedo() {
        return !redoStack.isEmpty();
    }

    public int undoDepth() {
        return undoStack.size();
    }

    public int redoDepth() {
        return redoStack.size();
    }

    public void clear() {
        undoStack.clear();
        redoStack.clear();
    }

    /** The ids a snapshot would touch, for a test or a debug overlay. */
    public static List<String> idsOf(Snapshot snapshot) {
        return Collections.unmodifiableList(new ArrayList<String>(snapshot.elements().keySet()));
    }
}
