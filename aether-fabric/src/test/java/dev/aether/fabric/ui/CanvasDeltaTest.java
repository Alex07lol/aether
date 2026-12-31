package dev.aether.fabric.ui;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.util.Random;

public final class CanvasDeltaTest {
    public static void main(String[] args) {
        CanvasDelta delta = new CanvasDelta();
        BufferedImage image = new BufferedImage(2080, 1200, BufferedImage.TYPE_INT_ARGB);
        Rectangle full = new Rectangle(0, 0, 2080, 1200);
        if (!full.equals(delta.update(image)) || delta.update(image) != null) throw new AssertionError("initial");
        image.setRGB(2000, 15, -1);
        image.setRGB(2079, 54, -1);
        if (!new Rectangle(2000, 15, 80, 40).equals(delta.update(image))) throw new AssertionError("patch");
        image.setRGB(50, 610, -1);
        image.setRGB(80, 37, -1);
        if (!new Rectangle(80, 37, 1, 1).equals(delta.update(image, 92))
                || !new Rectangle(50, 610, 1, 1).equals(delta.update(image))) throw new AssertionError("header");
        delta.reset();
        if (!full.equals(delta.update(image))) throw new AssertionError("reopen");
        image = new BufferedImage(61, 43, BufferedImage.TYPE_INT_ARGB);
        delta.update(image);
        Random random = new Random(13);
        for (int i = 1; i <= 500; i++) {
            Rectangle expected = null;
            for (int j = 0; j < i % 11; j++) {
                int x = random.nextInt(61), y = random.nextInt(43);
                image.setRGB(x, y, i);
                Rectangle pixel = new Rectangle(x, y, 1, 1);
                expected = expected == null ? pixel : expected.union(pixel);
            }
            if (!java.util.Objects.equals(expected, delta.update(image)) || delta.update(image) != null)
                throw new AssertionError("delta " + i);
        }
        HoverZones zones = new HoverZones();
        zones.record(4, 5, 0, 0, 200, 80);
        zones.record(4, 5, 150, 5, 18, 18);
        if (zones.changed(110, 5) || !zones.changed(150, 5) || !zones.changed(201, 5))
            throw new AssertionError("nested hover");
        zones.clear();
        if (zones.changed(150, 5)) throw new AssertionError("stale hover");
        System.out.println("CanvasDeltaTest passed");
    }
}
