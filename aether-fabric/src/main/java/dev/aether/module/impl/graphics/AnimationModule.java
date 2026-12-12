package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Animation module - controls entity animation speed.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Speeds up or slows down animations.
 */
public class AnimationModule extends AbstractModule {

    public static final String ID = "animation";

    public AnimationModule() {
        super(ModuleMetadata.builder(ID, "Animation")
            .category(ModuleCategory.GRAPHICS)
            .description("Control entity animation speed")
            .build());

        addNumber("speed", "Speed", 1, 1, 5, 1)
            .description("Animation multiplier (1-5)");
        addKeybind("keybind", "Keybind", Keyboard.KEY_L);
    }
}