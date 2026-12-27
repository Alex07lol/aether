package dev.aether.fabric.studio.render;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Offline temporal subframe motion-blur planner and GPU floating-point accumulator.
 * Evaluates normalized sample offsets and weights (Equal, Triangular, Gaussian)
 * and accumulates rendered subframes in linear-space RGBA16F when supported.
 */
public final class TemporalAccumulator {

    public enum WeightCurve { EQUAL, TRIANGULAR, GAUSSIAN }

    private int accumFbo = -1;
    private int accumTex = -1;
    private int width;
    private int height;
    private boolean supported = true;

    public static double[] computeWeights(int sampleCount, WeightCurve curve) {
        int n = Math.max(1, sampleCount);
        double[] w = new double[n];
        double sum = 0.0D;
        for (int i = 0; i < n; i++) {
            double u = n == 1 ? 0.5D : (double) i / (n - 1);
            double v;
            if (curve == WeightCurve.TRIANGULAR) {
                v = 1.0D - Math.abs(2.0D * u - 1.0D) * 0.8D;
            } else if (curve == WeightCurve.GAUSSIAN) {
                double d = (u - 0.5D) / 0.25D;
                v = Math.exp(-0.5D * d * d);
            } else {
                v = 1.0D;
            }
            w[i] = v;
            sum += v;
        }
        for (int i = 0; i < n; i++) w[i] /= sum;
        return w;
    }

    public static double[] sampleTimeOffsets(int sampleCount, double shutterAngleDeg) {
        int n = Math.max(1, sampleCount);
        double span = Math.max(0.0D, Math.min(360.0D, shutterAngleDeg)) / 360.0D;
        double[] offsets = new double[n];
        for (int i = 0; i < n; i++) {
            offsets[i] = n == 1 ? 0.0D : (-0.5D * span) + ((double) i / (n - 1)) * span;
        }
        return offsets;
    }

    public boolean ensureSize(int w, int h) {
        if (!supported || w <= 0 || h <= 0) return false;
        if (accumFbo != -1 && width == w && height == h) return true;
        dispose();
        try {
            accumTex = GL11.glGenTextures();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, accumTex);
            GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL30.GL_RGBA16F, w, h, 0, GL11.GL_RGBA, GL11.GL_FLOAT, (java.nio.ByteBuffer) null);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
            GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);

            accumFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, accumFbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, accumTex, 0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, 0);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                dispose();
                supported = false;
                return false;
            }
            width = w;
            height = h;
            return true;
        } catch (Throwable ignored) {
            dispose();
            supported = false;
            return false;
        }
    }

    public boolean isSupported() { return supported; }
    public int fboId() { return accumFbo; }

    public void dispose() {
        if (accumFbo != -1) {
            try { GL30.glDeleteFramebuffers(accumFbo); } catch (Throwable ignored) {}
            accumFbo = -1;
        }
        if (accumTex != -1) {
            try { GL11.glDeleteTextures(accumTex); } catch (Throwable ignored) {}
            accumTex = -1;
        }
    }
}
