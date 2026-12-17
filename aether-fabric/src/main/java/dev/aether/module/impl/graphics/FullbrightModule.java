package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Fullbright module - makes all areas bright regardless of lighting.
 * <p>
 * Brightness scales the gamma lift from 0 to 100 percent; 100 is the full bright gamma of 16.
 */
public class FullbrightModule extends AbstractModule {

    public static final String ID = "fullbright";

    public FullbrightModule() {
        super(ModuleMetadata.builder(ID, "Fullbright")
            .category(ModuleCategory.GRAPHICS)
            .description("Makes all areas bright")
            .build());

        addNumber("brightness", "Brightness %", 100, 0, 100, 5)
            .description("Strength of the gamma lift, in percent; 100 is full bright");
        addKeybind("keybind", "Keybind", Keyboard.KEY_F);
    }
}
