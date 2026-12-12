package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Particles module - controls particle effects.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Reduces or removes particle effects.
 */
public class ParticlesModule extends AbstractModule {

    public static final String ID = "particles";

    public ParticlesModule() {
        super(ModuleMetadata.builder(ID, "Particles")
            .category(ModuleCategory.GRAPHICS)
            .description("Control particle effects")
            .build());

        addBool("reduced", "Reduced Particles", true)
            .description("Reduce particle count and frequency");
        addBool("disabled", "Disabled", false)
            .description("Disable all particle effects");
        addKeybind("keybind", "Keybind", Keyboard.KEY_J);
    }
}