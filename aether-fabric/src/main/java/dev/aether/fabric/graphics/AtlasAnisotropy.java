package dev.aether.fabric.graphics;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.TextureQualityModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureMap;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.EXTTextureFilterAnisotropic;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GLContext;

/** Applies the requested atlas filter without changing the active GL texture binding. */
public final class AtlasAnisotropy {
    private AtlasAnisotropy() {}

    public static boolean isSupported() {
        return maxSupported() > 1;
    }

    public static int maxSupported() {
        if (AetherFabricClient.isGlRendering() && (!Display.isCreated()
            || !GLContext.getCapabilities().GL_EXT_texture_filter_anisotropic)) return 1;
        return Math.max(1, Math.min(16,
            (int) GL11.glGetFloat(EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
    }

    public static void applyCurrent() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        TextureMap atlas = mc.getTextureMapBlocks();
        if (atlas == null) return;
        apply(atlas);
    }

    public static void apply(TextureMap atlas) {
        int maximum = maxSupported();
        if (maximum <= 1) return;
        AbstractModule module = AbstractModule.getModule(TextureQualityModule.ID);
        int requested = module != null && module.isEnabled()
            ? module.intValue("anisotropy", 1) : 1;
        float level = Math.max(1.0f, Math.min(requested, maximum));
        int previous = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, atlas.getGlTextureId());
            GL11.glTexParameterf(GL11.GL_TEXTURE_2D,
                EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT, level);
            if (dev.aether.fabric.debug.UiProbe.HOOKS)
                dev.aether.fabric.debug.UiProbe.hit("atlas filter " + level + "x");
        } finally {
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, previous);
        }
    }
}
