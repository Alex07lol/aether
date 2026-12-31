package dev.aether.fabric.ui;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/** Shared image operations that can run before game classes load. */
final class BrandImage {
    private BrandImage() {}

    static BufferedImage crop(BufferedImage image) {
        int left = image.getWidth(), top = image.getHeight(), right = -1, bottom = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) < 16) continue;
                left = Math.min(left, x);
                top = Math.min(top, y);
                right = Math.max(right, x);
                bottom = Math.max(bottom, y);
            }
        }
        if (right < left) return image;
        int x = Math.max(0, left - 2), y = Math.max(0, top - 2);
        return image.getSubimage(x, y,
            Math.min(image.getWidth() - x, right - x + 3),
            Math.min(image.getHeight() - y, bottom - y + 3));
    }

    /** Premultiplied intermediate levels preserve fine edges when reducing the supplied emblem. */
    static BufferedImage reduce(BufferedImage source, int w, int h) {
        while (source.getWidth() != w || source.getHeight() != h) {
            int nextW = Math.max(w, source.getWidth() / 2);
            int nextH = Math.max(h, source.getHeight() / 2);
            BufferedImage next = new BufferedImage(nextW, nextH, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, 0, 0, nextW, nextH, null);
            g.dispose();
            source = next;
        }
        return source;
    }

    // Contrast for text and checkmarks on arbitrary user-supplied fills.
    static int ink(int rgb) {
        double luminance = .2126 * linear(rgb >> 16) + .7152 * linear(rgb >> 8) + .0722 * linear(rgb);
        return luminance > .179 ? 0xff000000 : 0xffffffff;
    }

    private static double linear(int channel) {
        double c = (channel & 255) / 255.0;
        return c <= .04045 ? c / 12.92 : Math.pow((c + .055) / 1.055, 2.4);
    }
}
