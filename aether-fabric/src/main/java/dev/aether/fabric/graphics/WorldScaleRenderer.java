package dev.aether.fabric.graphics;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.performance.WorldScale;
import dev.aether.module.impl.performance.AdaptiveModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.OpenGlHelper;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GLContext;

/** One reusable color/depth target for the mono world pass. No HUD or menu scaling. */
public final class WorldScaleRenderer {
    private static int fbo, color, depth, width, height, destination, displayW, displayH;
    private static boolean active, failed, shade, shadows;
    private WorldScaleRenderer() {}
    public static int worldWidth() { return fbo==0 ? 0 : width; }

    public static void begin(int pass) {
        if (active || failed || pass != 2 || !AetherFabricClient.isGlRendering()) return;
        int requested = Math.min(VideoProfile.Option.SCALE.get(), AdaptiveModule.worldPercent());
        shade = WorldShader.requested();
        shadows = ContactShadows.requested();
        if (requested >= 100 && !shade && !shadows) {
            if (fbo != 0) release();
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null || mc.thePlayer == null || mc.thePlayer.isSpectator()
                || mc.gameSettings.anaglyph || mc.entityRenderer.isShaderActive()
                || !OpenGlHelper.isFramebufferEnabled()) return;
        displayW = mc.displayWidth;
        displayH = mc.displayHeight;
        int scale = VideoProfile.scale(requested, displayW, displayH);
        if ((scale >= 100 && !shade && !shadows) || displayW <= 0 || displayH <= 0) return;
        try {
            if (!GLContext.getCapabilities().OpenGL30) { failed = true; return; }
            destination = mc.getFramebuffer().framebufferObject;
            if (destination <= 0 || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != destination
                    || GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) != destination
                    || GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_SAMPLES) > 0) return;
            int w = displayW * scale / 100, h = displayH * scale / 100;
            if (fbo == 0 || width != w || height != h) allocate(w, h);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            GL11.glViewport(0, 0, width, height);
            active = true;
        } catch (RuntimeException | LinkageError error) {
            failed = true;
            System.err.println("[Aether] Disabled dynamic resolution: " + error);
        }
    }

    private static void allocate(int w, int h) {
        release();
        int previous = GL11.glGetInteger(GL30.GL_RENDERBUFFER_BINDING);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            fbo = GL30.glGenFramebuffers();
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, fbo);
            color = UiBlurRenderer.makeTexture(w, h);
            GL30.glFramebufferTexture2D(GL30.GL_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0,
                    GL11.GL_TEXTURE_2D, color, 0);
            depth = GL30.glGenRenderbuffers();
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, depth);
            GL30.glRenderbufferStorage(GL30.GL_RENDERBUFFER, GL14.GL_DEPTH_COMPONENT24, w, h);
            GL30.glFramebufferRenderbuffer(GL30.GL_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL30.GL_RENDERBUFFER, depth);
            if (GL30.glCheckFramebufferStatus(GL30.GL_FRAMEBUFFER) != GL30.GL_FRAMEBUFFER_COMPLETE)
                throw new IllegalStateException("Incomplete world target");
            width = w;
            height = h;
        } catch (RuntimeException | LinkageError error) {
            release();
            throw error;
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture);
            GL30.glBindRenderbuffer(GL30.GL_RENDERBUFFER, previous);
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, destination);
        }
    }

    public static void beforeHand(float partial) {
        if (active && shadows && GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING) == fbo
                && GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) == fbo) {
            shadows = false;
            ContactShadows.draw(width, height, partial);
        }
    }

    public static void end() {
        if (!active) return;
        active = false;
        try {
            if (GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != fbo) {
                // A renderer took ownership mid-pass. Do not overwrite its output.
                failed = true;
                return;
            }
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, destination);
            if (shade && WorldShader.composite(color, width, height, displayW, displayH)) return;
            GL30.glBlitFramebuffer(0, 0, width, height, 0, 0, displayW, displayH,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        } finally {
            GL30.glBindFramebuffer(GL30.GL_FRAMEBUFFER, destination);
            GL11.glViewport(0, 0, displayW, displayH);
            if (failed) release();
        }
    }

    public static void shutdown() {
        release();
        ContactShadows.release();
        WorldShader.shutdown();
    }

    private static void release() {
        if (color != 0) GL11.glDeleteTextures(color);
        if (depth != 0) GL30.glDeleteRenderbuffers(depth);
        if (fbo != 0) GL30.glDeleteFramebuffers(fbo);
        fbo = color = depth = width = height = 0;
    }
}
