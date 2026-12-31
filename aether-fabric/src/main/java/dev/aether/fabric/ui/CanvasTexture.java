package dev.aether.fabric.ui;

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.opengl.GL11;

final class CanvasTexture {
    private final CanvasDelta delta = new CanvasDelta();

    void reset() { delta.reset(); }

    int upload(int texture, BufferedImage canvas) {
        return upload(texture, canvas, canvas.getHeight());
    }

    int upload(int texture, BufferedImage canvas, int rows) {
        if (texture < 0) delta.reset();
        Rectangle r = delta.update(canvas, rows);
        if (r == null) return texture;
        if (texture < 0) {
            texture = GL11.glGenTextures();
            TextureUtil.uploadTextureImage(texture, canvas);
            net.minecraft.client.renderer.GlStateManager.bindTexture(texture);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        } else {
            BufferedImage patch = canvas.getSubimage(r.x, r.y, r.width, r.height);
            TextureUtil.uploadTextureImageSub(texture, patch, r.x, r.y, true, false);
        }
        return texture;
    }
}
