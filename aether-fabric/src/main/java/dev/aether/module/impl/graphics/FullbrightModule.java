package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Fullbright module - makes all areas bright regardless of lighting.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Removes darkness from caves,
 * night, and other low-light areas.
 */
public class FullbrightModule extends AbstractModule {

    public static final String ID = "fullbright";

    public FullbrightModule() {
        super(ModuleMetadata.builder(ID, "Fullbright")
            .category(ModuleCategory.GRAPHICS)
            .description("Makes all areas bright")
            .build());

        addBool("enabled", "Enabled", true)
            .description("Toggle fullbright mode");
        addKeybind("keybind", "Keybind", Keyboard.KEY_F);
    }
}