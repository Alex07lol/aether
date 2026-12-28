package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

public final class WorldShaderModule extends AbstractModule {
    private static WorldShaderModule instance;

    public WorldShaderModule() {
        super(ModuleMetadata.builder("world_shader", "World Shader")
                .category(ModuleCategory.GRAPHICS)
                .description("OpenGL color and sharpening pass before HUD rendering. Shares the dynamic resolution target.").build());
        addNumber("saturation", "Saturation (%)", 110, 0, 200, 5);
        addNumber("contrast", "Contrast (%)", 100, 50, 150, 5);
        addNumber("sharpness", "Sharpness (%)", 0, 0, 100, 5);
        instance = this;
    }

    public static WorldShaderModule enabledInstance() {
        return instance != null && instance.isEnabled() ? instance : null;
    }
}
