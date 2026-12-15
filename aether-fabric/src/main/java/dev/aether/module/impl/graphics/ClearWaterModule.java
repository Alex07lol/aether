package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/**
 * Clear Water module - lowers the alpha of water blocks.
 * <p>
 * {@code BlockFluidRendererMixin} changes the vertex alpha of water quads while
 * {@code BlockFluidRenderer.renderFluid} writes them; lava keeps vanilla alpha. The chunk mesh
 * keeps the old alpha, so the world renderers reload when the module is turned on or off, and
 * when the opacity slider changes while the module is on.
 */
public class ClearWaterModule extends AbstractModule {

    public static final String ID = "clear_water";

    public ClearWaterModule() {
        super(ModuleMetadata.builder(ID, "Clear Water")
            .category(ModuleCategory.GRAPHICS)
            .description("Lowers the alpha of water blocks")
            .build());
        addNumber("opacity", "Water Opacity %", 50, 0, 100, 5)
            .description("Alpha of water blocks as a percentage of vanilla; 100 is vanilla")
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

    /** Multiplier applied to the water vertex alpha; 1 means vanilla. */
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
