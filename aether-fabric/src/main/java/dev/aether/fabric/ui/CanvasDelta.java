package dev.aether.fabric.ui;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;

/** Tracks tightly packed ARGB canvases owned by the UI. Never reads GPU memory. */
final class CanvasDelta {
    private int[] previous;

    void reset() { previous = null; }

    Rectangle update(BufferedImage image) {
        return update(image, image.getHeight());
    }

    Rectangle update(BufferedImage image, int rows) {
        int width = image.getWidth(), height = image.getHeight();
        int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
        if (previous == null || previous.length != pixels.length) {
            previous = pixels.clone();
            return new Rectangle(0, 0, width, height);
        }
        int left = width, right = -1, top = height, bottom = -1;
        for (int y = 0, start = 0; y < rows; y++, start += width) {
            int x = 0;
            while (x < width && previous[start+x] == pixels[start+x]) x++;
            if (x == width) continue;
            int end = width - 1;
            while (end > x && previous[start+end] == pixels[start+end]) end--;
            System.arraycopy(pixels, start+x, previous, start+x, end-x+1);
            left = Math.min(left, x);
            right = Math.max(right, end);
            top = Math.min(top, y);
            bottom = y;
        }
        return bottom < 0 ? null : new Rectangle(left, top, right-left+1, bottom-top+1);
    }
}
