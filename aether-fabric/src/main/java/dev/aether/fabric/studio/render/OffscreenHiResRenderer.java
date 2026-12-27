package dev.aether.fabric.studio.render;

import net.minecraft.client.shader.Framebuffer;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Independent offscreen high-resolution & supersampled renderer (720p..8K, 1x..4x)
 * clamped safely to hardware {@code GL_MAX_TEXTURE_SIZE}.
 */
public final class OffscreenHiResRenderer {

    private Framebuffer renderFbo;
    private Framebuffer resolveFbo;
    private int renderW, renderH;
    private int outW, outH;

    public static int[] clampDimensions(int reqW, int reqH, int supersample, int maxTexSize) {
        int ss = Math.max(1, Math.min(4, supersample));
        int safeOutW = Math.max(2, Math.min(maxTexSize, reqW & ~1));
        int safeOutH = Math.max(2, Math.min(maxTexSize, reqH & ~1));
        int ssW = Math.min(maxTexSize, safeOutW * ss) & ~1;
        int ssH = Math.min(maxTexSize, safeOutH * ss) & ~1;
        return new int[] { safeOutW, safeOutH, Math.max(2, ssW), Math.max(2, ssH) };
    }

    public Framebuffer prepare(int reqW, int reqH, int supersample) {
        int maxTex = Math.max(2048, GL11.glGetInteger(GL11.GL_MAX_TEXTURE_SIZE));
        int[] dims = clampDimensions(reqW, reqH, supersample, maxTex);
        outW = dims[0];
        outH = dims[1];
        int ssW = dims[2];
        int ssH = dims[3];
        if (renderFbo == null || renderW != ssW || renderH != ssH) {
            dispose();
            renderFbo = new Framebuffer(ssW, ssH, true);
            resolveFbo = (ssW != outW || ssH != outH) ? new Framebuffer(outW, outH, false) : renderFbo;
            renderW = ssW;
            renderH = ssH;
        }
        renderFbo.bindFramebuffer(true);
        return renderFbo;
    }

    /** Downscales supersampled render FBO into output FBO and returns the resolved FBO. */
    public Framebuffer resolve() {
        if (renderFbo == null) return null;
        if (resolveFbo != renderFbo) {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, renderFbo.framebufferObject);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, resolveFbo.framebufferObject);
            GL30.glBlitFramebuffer(0, 0, renderW, renderH, 0, 0, outW, outH,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            resolveFbo.bindFramebuffer(false);
        }
        return resolveFbo;
    }

    public void dispose() {
        if (resolveFbo != null && resolveFbo != renderFbo) {
            resolveFbo.deleteFramebuffer();
        }
        if (renderFbo != null) {
            renderFbo.deleteFramebuffer();
        }
        resolveFbo = null;
        renderFbo = null;
    }
}
