package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

public class MotionBlurModule extends AbstractModule {
    public MotionBlurModule() {
        super(ModuleMetadata.builder("graphics.motion_blur", "Motion Blur")
            .category(ModuleCategory.GRAPHICS)
            .description("Post-processing motion blur effect")
            .build());

        addBool("enabled", "Enabled", true);
        addNumber("decay", "Decay", 95).range(0, 100, 1);
        addNumber("strength", "Strength", 50).range(0, 100, 1);
    }
}