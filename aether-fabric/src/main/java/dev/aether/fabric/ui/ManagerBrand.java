package dev.aether.fabric.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/** Keep a small copy of the white menu emblem independent of the theme accent. */
final class ManagerBrand {
    private static final BufferedImage EMBLEM = load();

    private ManagerBrand() {}

    private static BufferedImage load() {
        BufferedImage source = BrandImage.crop(
                AetherMainMenuScreen.resourceImage("aether-emblem.png"));
        return BrandImage.reduce(source, 64, Math.max(1, Math.round(64f * source.getHeight() / source.getWidth())));
    }

    static void draw(Graphics2D g) {
        int height = Math.round(21f * EMBLEM.getHeight() / EMBLEM.getWidth());
        g.drawImage(EMBLEM, 16, 17 - height / 2, 21, height, null);
    }

    static int ink(int rgb) { return BrandImage.ink(rgb); }
}
