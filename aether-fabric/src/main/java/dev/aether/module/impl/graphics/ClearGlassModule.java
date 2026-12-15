package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

import org.lwjgl.input.Keyboard;

/**
 * Clear Glass module - draws glass and stained glass without their faces, so you can see
 * straight through glass blocks.
 * <p>
 * {@code ClearGlassMixin} returns false from {@code BlockBreakable.shouldSideBeRendered} for
 * glass and stained glass while the module is on. Chunk meshes hold the old glass faces, so the
 * renderers reload when the module is turned on or off.
 */
public class ClearGlassModule extends AbstractModule {

    public static final String ID = "clear_glass";

    public ClearGlassModule() {
        super(ModuleMetadata.builder(ID, "Clear Glass")
            .category(ModuleCategory.GRAPHICS)
            .description("Hides glass and stained glass block faces")
            .build());
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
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
