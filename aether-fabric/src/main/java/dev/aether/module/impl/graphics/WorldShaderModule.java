package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

public final class WorldShaderModule extends AbstractModule {
    private static WorldShaderModule instance;

    public WorldShaderModule() {
        super(ModuleMetadata.builder("world_shader", "World Shader")
                .category(ModuleCategory.GRAPHICS)
                .description("OpenGL world effects and local pack selection for OpenGL or compatible Astatine builds.").build());
        addBool("external", "Use Local Shader Pack", false);
        addText("pack", "Pack Folder or ZIP Name", "Aether Sample")
                .description("Trusted shaderpacks folder or ZIP. OpenGL reads final.fsh. Vulkan uses Astatine's saved pack selection.");
        addNumber("saturation", "Saturation (%)", 110, 0, 200, 5);
        addNumber("contrast", "Contrast (%)", 100, 50, 150, 5);
        addNumber("contact", "Sun Contact Shadows (%)", 0, 0, 70, 5)
                .description("Trace nearby daylight shadows in screen space. Adds a depth pass on OpenGL.");
        addNumber("sharpness", "Sharpness (%)", 0, 0, 100, 5);
        instance = this;
    }

    public static WorldShaderModule enabledInstance() {
        return instance != null && instance.isEnabled() ? instance : null;
    }
}
