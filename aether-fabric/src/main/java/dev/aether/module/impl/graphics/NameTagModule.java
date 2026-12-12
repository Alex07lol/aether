package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Name Tag module - controls name tag rendering.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Shows/hides name tags.
 */
public class NameTagModule extends AbstractModule {

    public static final String ID = "nametag";

    public NameTagModule() {
        super(ModuleMetadata.builder(ID, "Name Tag")
            .category(ModuleCategory.GRAPHICS)
            .description("Control name tag rendering")
            .build());

        addBool("show", "Show Name Tags", true)
            .description("Toggle name tag visibility");
        addKeybind("keybind", "Keybind", Keyboard.KEY_N);
    }
}
