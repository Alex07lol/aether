package dev.aether.fabric.ui;

/** Reuse hit boxes from the last paint. Overlapping controls can change independently. */
final class HoverZones {
    private int[] boxes = new int[80];
    private int size;

    void clear() { size = 0; }

    boolean record(int px, int py, int x, int y, int w, int h) {
        if (size == boxes.length) boxes = java.util.Arrays.copyOf(boxes, size * 2);
        boolean inside = px >= x && px <= x+w && py >= y && py <= y+h;
        boxes[size++] = x;
        boxes[size++] = x+w;
        boxes[size++] = y;
        boxes[size++] = y+h;
        boxes[size++] = inside ? 1 : 0;
        return inside;
    }

    boolean changed(int x, int y) {
        for (int i = 0; i < size; i += 5) {
            boolean inside = x >= boxes[i] && x <= boxes[i+1] && y >= boxes[i+2] && y <= boxes[i+3];
            if (inside != (boxes[i+4] == 1)) return true;
        }
        return false;
    }
}
