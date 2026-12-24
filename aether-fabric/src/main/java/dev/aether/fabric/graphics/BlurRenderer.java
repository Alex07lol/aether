package dev.aether.fabric.graphics;

import java.nio.ByteBuffer;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL30;

/**
 * Temporal motion blur for Minecraft 1.8.9 on Fabric (Legacy Fabric / Ornithe).
 * <p>
 * This is the part that never worked on Forge 1.8.9 in the Aether project: a real per-frame
 * post-processing pass. The approach is the one proven by luka-client's motion blur module:
 * the finished frame is copied into a texture and blended into a persistent history buffer,
 * then the history is drawn back over the screen. Because the weight of a new frame at a few
 * hundred FPS is far below 1/255, the history lives in 16-bit float textures; if float
 * framebuffers are unavailable an 8-bit screen copy is used instead.
 * <p>
 * All GL state the pass touches is saved and restored, so the HUD and the next frame render
 * exactly as they would without the mod.
 */
public final class BlurRenderer {

    /** Exactly the state groups this pass touches; GL_ALL_ATTRIB_BITS is far more expensive. */
    private static final int PASS_ATTRIB_BITS = GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT
        | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_TEXTURE_BIT
        | GL11.GL_TRANSFORM_BIT | GL11.GL_LIGHTING_BIT | GL11.GL_FOG_BIT
        | GL11.GL_SCISSOR_BIT | GL11.GL_VIEWPORT_BIT;

    // Float history path: one 8-bit scene copy plus one RGBA16F history texture.
    private static int sceneTexture;
    private static int historyTexture;
    private static int historyFbo;
    private static boolean fboTried;
    private static boolean fboOk;

    // 8-bit fallback: one texture holding the previous output.
    private static int fallbackTexture;

    private static int textureWidth = -1;
    private static int textureHeight = -1;
    private static boolean hasHistory;
    private static long lastBlendNanos;
    private static long lastPassNanos;
    private static Object lastPlayer;
    private static Object lastWorld;

    private static final boolean TEST = System.getenv("AETHER_BLUR_TEST") != null;
    private static boolean testDone;
    private static boolean failed;

    private BlurRenderer() {
    }

    /**
     * Decay check on the real GL pipeline: blends one white frame and then a few black ones and
     * reads the centre of the screen back after each pass. A working temporal blend leaves a
     * fraction of the white behind instead of going straight to black.
     */
    private static void runSelfTest(Minecraft mc) {
        testDone = true;
        int width = mc.displayWidth;
        int height = mc.displayHeight;
        System.out.println("[Aether][blurtest] screen=" + width + "x" + height
            + " level=" + BlurSettings.level + " mode=V" + (BlurSettings.mode + 1)
            + " floatFbo=" + fboOk);
        clearHistory();
        fill(1.0F);
        process(width, height, 0.0F, true);
        hasHistory = true;
        System.out.println("[Aether][blurtest] seed(white)=" + centrePercent(width, height));
        float keep = (float) AlphaMath.retention(
            AlphaMath.frameWeight(BlurSettings.level, BlurSettings.mode),
            AlphaMath.referenceDt(BlurSettings.referenceFps, 1), BlurSettings.referenceFps);
        for (int i = 0; i < 3; i++) {
            fill(0.0F);
            process(width, height, keep, false);
            System.out.println("[Aether][blurtest] black frame " + (i + 1)
                + " keep=" + String.format(java.util.Locale.ROOT, "%.4f", keep)
                + " centre=" + String.format(java.util.Locale.ROOT, "%.1f", centrePercent(width, height)));
        }
        clearHistory();
    }

    private static void fill(float value) {
        GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT | GL11.GL_SCISSOR_BIT);
        try {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GL11.glColorMask(true, true, true, true);
            GL11.glClearColor(value, value, value, 1.0F);
            GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        } finally {
            GL11.glPopAttrib();
        }
    }

    /** Mean of R, G and B over a 16x16 block in the middle of the bound framebuffer, in percent. */
    private static double centrePercent(int width, int height) {
        int size = 16;
        ByteBuffer pixels = org.lwjgl.BufferUtils.createByteBuffer(size * size * 4);
        GL11.glReadPixels(width / 2 - size / 2, height / 2 - size / 2, size, size,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, pixels);
        long sum = 0L;
        for (int i = 0; i < size * size; i++) {
            sum += (pixels.get(i * 4) & 0xFF) + (pixels.get(i * 4 + 1) & 0xFF)
                + (pixels.get(i * 4 + 2) & 0xFF);
        }
        return sum * 100.0 / (size * size * 3 * 255.0);
    }

    /** Called by the settings sync when the module is switched off or the world changes. */
    public static void reset() {
        release();
    }

    /**
     * The per-frame entry point, called after the world (and the first-person hand) have been
     * rendered and before the HUD is drawn.
     */
    public static void render(Minecraft mc) {
        if (!BlurSettings.enabled || failed) {
            return;
        }
        if (TEST && !testDone) {
            runSelfTest(mc);
            return;
        }
        long now = System.nanoTime();
        // Several vanilla profiler sections sit in the same method; make sure one frame blends once.
        if (now - lastPassNanos < 1000000L) {
            return;
        }
        lastPassNanos = now;
        try {
            if (BlurSettings.level <= 0) {
                clearHistory();
                return;
            }
            if (mc == null || mc.theWorld != lastWorld || mc.thePlayer != lastPlayer) {
                clearHistory();
                lastWorld = mc == null ? null : mc.theWorld;
                lastPlayer = mc == null ? null : mc.thePlayer;
            }
            int width = mc.displayWidth;
            int height = mc.displayHeight;
            if (width <= 0 || height <= 0) {
                return;
            }
            boolean first = !hasHistory || width != textureWidth || height != textureHeight;
            double dt = lastBlendNanos == 0L
                ? AlphaMath.referenceDt(BlurSettings.referenceFps, 1)
                : (now - lastBlendNanos) / 1_000_000_000.0;
            lastBlendNanos = now;
            float keep = first ? 0.0F : (float) AlphaMath.retention(
                AlphaMath.frameWeight(BlurSettings.level, BlurSettings.mode), dt, BlurSettings.referenceFps);
            process(width, height, keep, first);
            hasHistory = true;
            if (dev.aether.fabric.debug.UiProbe.HOOKS) dev.aether.fabric.debug.UiProbe.hit("motion blur");
        } catch (Throwable t) {
            // Never let a post-processing pass break the client: turn it off and drop the buffers.
            failed = true;
            System.err.println("[Aether] Motion blur disabled: " + t);
            release();
        }
    }

    public static void release() {
        if (fallbackTexture != 0) {
            GL11.glDeleteTextures(fallbackTexture);
            fallbackTexture = 0;
        }
        deleteFbo();
        lastWorld = lastPlayer = null;
        hasHistory = false;
        lastBlendNanos = 0L;
        textureWidth = -1;
        textureHeight = -1;
    }

    private static void clearHistory() {
        hasHistory = false;
        lastBlendNanos = 0L;
    }

    private static void process(int width, int height, float keep, boolean first) {
        if (ensureFbo(width, height)) {
            blendPass(width, height, keep, first);
        } else if (first) {
            capture(width, height);
        } else {
            blendAndCapture(width, height, keep);
        }
    }

    /* ------------------------------------------------------------------ */
    /*  float history path                                                */
    /* ------------------------------------------------------------------ */

    private static boolean ensureFbo(int width, int height) {
        if (fboTried && !fboOk) {
            return false;
        }
        if (historyFbo != 0 && width == textureWidth && height == textureHeight) {
            return true;
        }
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        int previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        try {
            deleteFbo();
            sceneTexture = makeTexture(width, height, GL11.GL_RGBA8, GL11.GL_UNSIGNED_BYTE);
            historyTexture = makeTexture(width, height, GL30.GL_RGBA16F, GL11.GL_FLOAT);
            historyFbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, historyFbo);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                GL11.GL_TEXTURE_2D, historyTexture, 0);
            int status = GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER);
            if (status != GL30.GL_FRAMEBUFFER_COMPLETE) {
                fboTried = true;
                fboOk = false;
                deleteFbo();
                return false;
            }
            fboTried = true;
            fboOk = true;
            textureWidth = width;
            textureHeight = height;
            return true;
        } catch (Throwable t) {
            fboTried = true;
            fboOk = false;
            deleteFbo();
            return false;
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
        }
    }

    private static int makeTexture(int width, int height, int internalFormat, int type) {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, internalFormat, width, height, 0,
            GL11.GL_RGBA, type, (ByteBuffer) null);
        return id;
    }

    private static void deleteFbo() {
        if (historyFbo != 0) {
            GL30.glDeleteFramebuffers(historyFbo);
        }
        historyFbo = 0;
        if (historyTexture != 0) {
            GL11.glDeleteTextures(historyTexture);
        }
        historyTexture = 0;
        if (sceneTexture != 0) {
            GL11.glDeleteTextures(sceneTexture);
        }
        sceneTexture = 0;
    }

    /** {@code history = history * keep + frame * (1 - keep)}, then show the history. */
    private static void blendPass(int width, int height, float keep, boolean first) {
        int previousFbo = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        try {
            beginPass();
            forceOpaque();
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, sceneTexture);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, historyFbo);
            GL11.glViewport(0, 0, width, height);
            if (first) {
                GL11.glDisable(GL11.GL_BLEND);
                drawQuad(sceneTexture, 1.0F, 1.0F);
            } else {
                GL11.glEnable(GL11.GL_BLEND);
                GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
                drawQuad(sceneTexture, 1.0F, 1.0F - keep);
            }

            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            GL11.glViewport(0, 0, width, height);
            GL11.glDisable(GL11.GL_BLEND);
            drawQuad(historyTexture, 1.0F, 1.0F);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, previousFbo);
            endPass();
        }
    }

    /**
     * The sky is drawn without writing alpha, so it would keep alpha 0 and never take part in the
     * blend. Writing alpha 1 over the whole screen (colour untouched) makes every pixel update.
     */
    private static void forceOpaque() {
        GL11.glColorMask(false, false, false, true);
        GL11.glClearColor(0.0F, 0.0F, 0.0F, 1.0F);
        GL11.glClear(GL11.GL_COLOR_BUFFER_BIT);
        GL11.glColorMask(true, true, true, true);
    }

    /* ------------------------------------------------------------------ */
    /*  8-bit fallback path                                               */
    /* ------------------------------------------------------------------ */

    private static void capture(int width, int height) {
        int previousActive = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        int previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL11.glPushAttrib(GL11.GL_COLOR_BUFFER_BIT);
            forceOpaque();
            GL11.glPopAttrib();
            ensureTexture(width, height);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, fallbackTexture);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture);
            GL13.glActiveTexture(previousActive);
        }
    }

    private static void blendAndCapture(int width, int height, float keep) {
        try {
            beginPass();
            forceOpaque();
            GL11.glEnable(GL11.GL_BLEND);
            GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
            ensureTexture(width, height);
            drawQuad(fallbackTexture, 1.0F, keep);
            GL11.glCopyTexSubImage2D(GL11.GL_TEXTURE_2D, 0, 0, 0, 0, 0, width, height);
        } finally {
            endPass();
        }
    }

    private static void ensureTexture(int width, int height) {
        if (fallbackTexture == 0) {
            fallbackTexture = GL11.glGenTextures();
        }
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, fallbackTexture);
        if (width == textureWidth && height == textureHeight) {
            return;
        }
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0,
            GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        textureWidth = width;
        textureHeight = height;
    }

    /* ------------------------------------------------------------------ */
    /*  shared pass setup                                                 */
    /* ------------------------------------------------------------------ */

    private static void beginPass() {
        GL11.glPushAttrib(PASS_ATTRIB_BITS);
        GL13.glActiveTexture(GL13.GL_TEXTURE0);
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glOrtho(0.0, 1.0, 0.0, 1.0, -1.0, 1.0);
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glPushMatrix();
        GL11.glLoadIdentity();

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        GL11.glDepthMask(false);
        GL11.glDisable(GL11.GL_ALPHA_TEST);
        GL11.glDisable(GL11.GL_CULL_FACE);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_FOG);
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glColorMask(true, true, true, true);
    }

    private static void endPass() {
        GL11.glMatrixMode(GL11.GL_TEXTURE);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_MODELVIEW);
        GL11.glPopMatrix();
        GL11.glMatrixMode(GL11.GL_PROJECTION);
        GL11.glPopMatrix();
        GL11.glPopAttrib();
    }

    private static void drawQuad(int textureId, float scale, float alpha) {
        GL11.glColor4f(scale, scale, scale, alpha);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, textureId);
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(0.0F, 0.0F);
        GL11.glVertex2f(0.0F, 0.0F);
        GL11.glTexCoord2f(1.0F, 0.0F);
        GL11.glVertex2f(1.0F, 0.0F);
        GL11.glTexCoord2f(1.0F, 1.0F);
        GL11.glVertex2f(1.0F, 1.0F);
        GL11.glTexCoord2f(0.0F, 1.0F);
        GL11.glVertex2f(0.0F, 1.0F);
        GL11.glEnd();
    }
}
