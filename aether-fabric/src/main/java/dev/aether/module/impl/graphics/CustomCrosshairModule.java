package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Custom Crosshair module - replaces the default crosshair with a custom one.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Allows crosshair customization.
 */
public class CustomCrosshairModule extends AbstractModule {

    public static final String ID = "custom_crosshair";

    public CustomCrosshairModule() {
        super(ModuleMetadata.builder(ID, "Custom Crosshair")
            .category(ModuleCategory.GRAPHICS)
            .description("Custom crosshair design")
            .build());

        addBool("enabled", "Enabled", true)
            .description("Toggle custom crosshair");
        addNumber("size", "Arm Length", 5, 2, 12, 1)
            .description("Length of each crosshair arm");
        addNumber("gap", "Center Gap", 3, 0, 10, 1)
            .description("Space between the crosshair arms");
        addNumber("thickness", "Thickness", 1, 1, 4, 1)
            .description("Crosshair line thickness");
        addColor("color", "Color", 0xFFFFFFFF)
            .description("Crosshair color");
        addKeybind("keybind", "Keybind", Keyboard.KEY_G);
    }
}
