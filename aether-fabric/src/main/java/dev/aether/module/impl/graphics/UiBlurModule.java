package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * UI Blur module - applies blur to the game's UI elements.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Makes the UI more readable.
 */
public class UiBlurModule extends AbstractModule {

    public static final String ID = "ui_blur";

    public UiBlurModule() {
        super(ModuleMetadata.builder(ID, "UI Blur")
            .category(ModuleCategory.GRAPHICS)
            .description("Blur UI elements")
            .build());

        addBool("enabled", "Enabled", false)
            .description("Apply blur to GUI elements");
        addNumber("radius", "Blur Radius", 5, 0, 20, 1)
            .description("Blur effect strength (0-20)");
        addKeybind("keybind", "Keybind", Keyboard.KEY_K);
    }
}