package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * No Hurt Cam module - prevents the camera from bobbing/damaging when taking fall damage.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Removes the "hurt camera" effect.
 */
public class NoHurtCamModule extends AbstractModule {

    public static final String ID = "no_hurt_cam";

    public NoHurtCamModule() {
        super(ModuleMetadata.builder(ID, "No Hurt Cam")
            .category(ModuleCategory.GRAPHICS)
            .description("Prevents hurt camera effect")
            .build());

        addBool("enabled", "Enabled", true)
            .description("Disable hurt camera bobbing");
        addKeybind("keybind", "Keybind", Keyboard.KEY_H);
    }
}