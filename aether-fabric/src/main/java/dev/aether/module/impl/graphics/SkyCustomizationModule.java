package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Sky Customization module - customizes the sky rendering.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Changes sky color and appearance.
 */
public class SkyCustomizationModule extends AbstractModule {

    public static final String ID = "sky_customization";

    public SkyCustomizationModule() {
        super(ModuleMetadata.builder(ID, "Sky Customization")
            .category(ModuleCategory.GRAPHICS)
            .description("Customize sky appearance")
            .build());

        addBool("enabled", "Enabled", true)
            .description("Enable sky customization");
        addBool("stars", "Show Stars", true)
            .description("Toggle star rendering");
        addBool("sun", "Show Sun", true)
            .description("Toggle sun rendering");
        addBool("moon", "Show Moon", true)
            .description("Toggle moon rendering");
        addKeybind("keybind", "Keybind", Keyboard.KEY_O);
    }
}