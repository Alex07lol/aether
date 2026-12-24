package dev.aether.hud;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Relative placement of HUD elements: which element one follows, on which edge, by how much.
 * <p>
 * Anchoring is what makes a layout survive a change of element size or scale - "CPS under the
 * keystrokes" keeps meaning that when the keystrokes box grows - while a plain x/y pair would drift
 * apart. The graph is a tree by construction: {@link #attach} refuses an edge that would close a
 * cycle, so resolution can never recurse forever and a stuck layout cannot hang the editor.
 * <p>
 * Resolution is a pure function of the layout, the links and the measured sizes. Nothing here
 * touches OpenGL, which is what lets the alignment rules be unit tested.
 */
public final class HudAnchorGraph {

    /** Which edge of the parent a child follows. */
    public enum Edge {
        /** The child sits under the parent, left edges aligned plus the offset. */
        BELOW,
        /** The child sits above the parent. */
        ABOVE,
        /** The child sits to the right of the parent. */
        RIGHT_OF,
        /** The child sits to the left of the parent. */
        LEFT_OF,
        /** The child's left edge is the parent's left edge (a stack that keeps its width). */
        ALIGN_LEFT,
        /** The child's right edge is the parent's right edge (right-aligned numbers). */
        ALIGN_RIGHT,
        /** The child's top edge is the parent's top edge. */
        ALIGN_TOP,
        /** The child's bottom edge is the parent's bottom edge. */
        ALIGN_BOTTOM
    }

    /** One resolved relation. */
    public static final class Link {
        private final String child;
        private final String parent;
        private final Edge edge;
        private final int offsetX;
        private final int offsetY;

        Link(String child, String parent, Edge edge, int offsetX, int offsetY) {
            this.child = child;
            this.parent = parent;
            this.edge = edge;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
        }

        public String child() {
            return child;
        }

        public String parent() {
            return parent;
        }

        public Edge edge() {
            return edge;
        }

        public int offsetX() {
            return offsetX;
        }

        public int offsetY() {
            return offsetY;
        }

        public Link withOffsets(int x, int y) {
            return new Link(child, parent, edge, x, y);
        }

        @Override
        public String toString() {
            return child + " " + edge + " " + parent;
        }
    }

    /** A resolved top-left corner. */
    public static final class Point {
        private final int x;
        private final int y;

        Point(int x, int y) {
            this.x = x;
            this.y = y;
        }

        public int x() {
            return x;
        }

        public int y() {
            return y;
        }

        @Override
        public String toString() {
            return "(" + x + ", " + y + ")";
        }
    }

    private final Map<String, Link> links = new LinkedHashMap<String, Link>();

    /**
     * Anchors {@code child} to {@code parent}.
     *
     * @throws IllegalArgumentException when either id is blank, the child is the parent, or the edge
     *     would close a cycle (including re-anchoring a parent under its own descendant)
     */
    public void attach(String child, String parent, Edge edge) {
        attach(child, parent, edge, 0, 0);
    }

    public void attach(String child, String parent, Edge edge, int offsetX, int offsetY) {
        if (child == null || child.trim().isEmpty()) {
            throw new IllegalArgumentException("An anchor needs a child.");
        }
        if (parent == null || parent.trim().isEmpty()) {
            throw new IllegalArgumentException("An anchor needs a parent.");
        }
        if (child.equals(parent)) {
            throw new IllegalArgumentException("An element cannot anchor to itself: " + child);
        }
        if (edge == null) {
            throw new IllegalArgumentException("An anchor needs an edge.");
        }
        if (wouldCycle(child, parent)) {
            throw new IllegalArgumentException("Anchoring " + child + " to " + parent + " would create a cycle.");
        }
        links.put(child, new Link(child, parent, edge, offsetX, offsetY));
    }

    private boolean wouldCycle(String child, String parent) {
        String cursor = parent;
        int guard = links.size() + 1;
        while (cursor != null && guard-- > 0) {
            if (cursor.equals(child)) {
                return true;
            }
            Link next = links.get(cursor);
            cursor = next == null ? null : next.parent();
        }
        return false;
    }

    public void detach(String child) {
        links.remove(child);
    }

    public void clear() {
        links.clear();
    }

    public Link linkOf(String child) {
        return links.get(child);
    }

    public boolean isAnchored(String child) {
        return links.containsKey(child);
    }

    public int size() {
        return links.size();
    }

    public List<Link> all() {
        return Collections.unmodifiableList(new ArrayList<Link>(links.values()));
    }

    /**
     * Resolves a child's corner from its parent's current geometry and the measured sizes.
     * <p>
     * A missing or zero size degrades to a plain offset rather than an error: the editor asks for
     * positions before an element has been drawn at least once.
     */
    public Point resolve(HudLayout layout, String id, HudSize.Source sizes) {
        Link link = links.get(id);
        if (link == null) {
            HudElement element = layout.get(id);
            return new Point(element.x(), element.y());
        }
        HudElement parentElement = layout.find(link.parent());
        HudElement childElement = layout.get(id);
        if (parentElement == null) {
            return new Point(childElement.x(), childElement.y());
        }
        HudSize parent = sizeOf(sizes, link.parent());
        HudSize child = sizeOf(sizes, id);
        int px = parentElement.x();
        int py = parentElement.y();
        switch (link.edge()) {
            case BELOW:
                return new Point(px + link.offsetX(), py + parent.height() + link.offsetY());
            case ABOVE:
                return new Point(px + link.offsetX(), py - child.height() + link.offsetY());
            case RIGHT_OF:
                return new Point(px + parent.width() + link.offsetX(), py + link.offsetY());
            case LEFT_OF:
                return new Point(px - child.width() + link.offsetX(), py + link.offsetY());
            case ALIGN_RIGHT:
                return new Point(px + parent.width() - child.width() + link.offsetX(), py + link.offsetY());
            case ALIGN_BOTTOM:
                return new Point(px + link.offsetX(), py + parent.height() - child.height() + link.offsetY());
            case ALIGN_TOP:
                return new Point(px + link.offsetX(), py + link.offsetY());
            case ALIGN_LEFT:
            default:
                return new Point(px + link.offsetX(), py + link.offsetY());
        }
    }

    /**
     * Moves every anchored element onto its resolved position.
     * <p>
     * Parents are resolved before children, so a chain of three elements settles in one pass.
     *
     * @return how many elements moved
     */
    public int apply(HudLayout layout, HudSize.Source sizes) {
        int moved = 0;
        List<String> order = topologicalOrder();
        for (String id : order) {
            Link link = links.get(id);
            if (link == null || layout.find(id) == null || layout.find(link.parent()) == null) {
                continue;
            }
            Point point = resolve(layout, id, sizes);
            HudElement element = layout.get(id);
            if (element.x() != point.x() || element.y() != point.y()) {
                element.moveTo(point.x(), point.y());
                moved++;
            }
        }
        return moved;
    }

    /** @return the anchored ids, parents before children. */
    public List<String> topologicalOrder() {
        List<String> ordered = new ArrayList<String>();
        for (String id : links.keySet()) {
            addWithAncestors(id, ordered);
        }
        return Collections.unmodifiableList(ordered);
    }

    private void addWithAncestors(String id, List<String> ordered) {
        if (ordered.contains(id)) {
            return;
        }
        Link link = links.get(id);
        if (link != null && !link.parent().equals(id)) {
            addWithAncestors(link.parent(), ordered);
        }
        if (!ordered.contains(id)) {
            ordered.add(id);
        }
    }

    /**
     * Re-anchors every child of {@code parent} after the parent moved or resized - the editor calls
     * this from its drag handler so a dragged box carries its dependants.
     */
    public int realignChildren(HudLayout layout, String parent, HudSize.Source sizes) {
        int moved = 0;
        for (Link link : all()) {
            if (!link.parent().equals(parent) || layout.find(link.child()) == null) {
                continue;
            }
            Point point = resolve(layout, link.child(), sizes);
            HudElement child = layout.get(link.child());
            if (child.x() != point.x() || child.y() != point.y()) {
                child.moveTo(point.x(), point.y());
                moved++;
            }
        }
        return moved;
    }

    private static HudSize sizeOf(HudSize.Source sizes, String id) {
        if (sizes == null) {
            return HudSize.UNKNOWN;
        }
        HudSize size = sizes.sizeOf(id);
        return size == null ? HudSize.UNKNOWN : size;
    }
}
