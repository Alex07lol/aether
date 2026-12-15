package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/**
 * Clear Glass module - lowers the alpha of stained glass blocks.
 * <p>
 * {@code BlockModelRendererMixin} changes the alpha byte of the vertex colour of stained glass
 * quads in {@code BlockModelRenderer.renderModelStandardQuads} and
 * {@code renderModelAmbientOcclusionQuads}. Plain glass stays as vanilla: it is drawn on the
 * cutout layer, which does not blend, so vertex alpha cannot make it see-through. Chunk meshes
 * keep the old alpha, so the world renderers reload when the module is turned on or off, and when
 * the opacity slider changes while the module is on.
 */
public class ClearGlassModule extends AbstractModule {

    public static final String ID = "clear_glass";

    public ClearGlassModule() {
        super(ModuleMetadata.builder(ID, "Clear Glass")
            .category(ModuleCategory.GRAPHICS)
            .description("Lowers the alpha of stained glass blocks")
            .build());
        addNumber("opacity", "Stained Glass Opacity %", 50, 0, 100, 5)
            .description("Alpha of stained glass blocks as a percentage of vanilla; 100 is vanilla")
            .onChange(new Runnable() {
                @Override
                public void run() {
                    if (isEnabled()) {
                        reloadWorldRenderers();
                    }
                }
            });
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }

    /** Multiplier applied to the stained glass vertex alpha; 1 means vanilla. */
    public static float opacityFactor() {
        AbstractModule module = AbstractModule.getModule(ID);
        if (module == null || !module.isEnabled()) {
            return 1.0F;
        }
        return module.intValue("opacity", 50) / 100.0F;
    }

    @Override
    protected void onEnable() {
        reloadWorldRenderers();
    }

    @Override
    protected void onDisable() {
        reloadWorldRenderers();
    }

    private static void reloadWorldRenderers() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.renderGlobal != null) {
            mc.renderGlobal.loadRenderers();
        }
    }
}
