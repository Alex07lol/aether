package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.GlintColorModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import net.minecraft.util.ResourceLocation;

import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;

/**
 * Builds the coloured enchantment glint texture for {@link GlintColorModule}. Written for Aether;
 * the idea of converting the vanilla glint to an alpha mask comes from luka's envoy module, but
 * the code and the tinting are new.
 * <p>
 * The vanilla glint image is read once per colour, each pixel is tinted by the module colour at
 * its own brightness, and the result is registered as a dynamic texture. When anything fails the
 * vanilla glint is used, so the game never loses the shine to a bug here.
 */
public final class GlintTint {

    private static final ResourceLocation VANILLA =
        new ResourceLocation("textures/misc/enchanted_item_glint.png");

    private static final Map<Integer, ResourceLocation> CACHE = new HashMap<Integer, ResourceLocation>();
    private static boolean failed;

    private GlintTint() {
    }

    /** True when the module is on and No Glint is on. */
    public static boolean hidden() {
        AbstractModule module = AbstractModule.getModule(GlintColorModule.ID);
        return module != null && module.isEnabled() && module.boolValue("noGlint", false);
    }

    /** The glint texture to bind for the current module colour, or the vanilla one. */
    public static ResourceLocation texture() {
        AbstractModule module = AbstractModule.getModule(GlintColorModule.ID);
        if (failed || module == null || !module.isEnabled()) {
            return VANILLA;
        }
        int color = module.intValue("color", 0xFF7C5CFF);
        synchronized (GlintTint.class) {
            ResourceLocation ready = CACHE.get(Integer.valueOf(color));
            if (ready != null) {
                return ready;
            }
            try {
                ready = build(color);
                CACHE.put(Integer.valueOf(color), ready);
                return ready;
            } catch (Throwable error) {
                failed = true;
                System.out.println("[Aether] Glint Color could not build a glint texture: " + error);
                return VANILLA;
            }
        }
    }

    private static ResourceLocation build(int color) throws Exception {
        Minecraft mc = Minecraft.getMinecraft();
        BufferedImage source = TextureUtil.readBufferedImage(
            mc.getResourceManager().getResource(VANILLA).getInputStream());
        int width = source.getWidth();
        int height = source.getHeight();
        int[] pixels = source.getRGB(0, 0, width, height, null, 0, width);
        int tintR = color >> 16 & 255;
        int tintG = color >> 8 & 255;
        int tintB = color & 255;
        for (int i = 0; i < pixels.length; i++) {
            int pixel = pixels[i];
            int alpha = pixel >>> 24 & 255;
            int brightness = ((pixel >> 16 & 255) + (pixel >> 8 & 255) + (pixel & 255)) / 3;
            int r = tintR * brightness / 255;
            int g = tintG * brightness / 255;
            int b = tintB * brightness / 255;
            pixels[i] = alpha << 24 | r << 16 | g << 8 | b;
        }
        BufferedImage tinted = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        tinted.setRGB(0, 0, width, height, pixels, 0, width);
        TextureManager textures = mc.getTextureManager();
        return textures.getDynamicTextureLocation("aether_glint_" + Integer.toHexString(color),
            new DynamicTexture(tinted));
    }
}
