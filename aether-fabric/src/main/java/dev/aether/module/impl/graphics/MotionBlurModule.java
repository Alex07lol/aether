package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Motion blur strength. The effect itself is applied per frame by the Fabric render hook; the
 * module only owns whether it is on (the module state) and how strong it is.
 */
public class MotionBlurModule extends AbstractModule {

    public static final String ID = "graphics.motion_blur";

    public MotionBlurModule() {
        super(ModuleMetadata.builder(ID, "Motion Blur")
            .category(ModuleCategory.GRAPHICS)
            .description("Per-frame temporal motion blur (post-processing)")
            .build());

        addNumber("strength", "Strength", 50).range(0, 100, 1);
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
