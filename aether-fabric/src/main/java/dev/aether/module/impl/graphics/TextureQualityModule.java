package dev.aether.module.impl.graphics;

import dev.aether.fabric.graphics.AtlasAnisotropy;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Optional OpenGL texture-atlas anisotropic filtering. */
public final class TextureQualityModule extends AbstractModule {
    public static final String ID = "texture_quality";

    public TextureQualityModule() {
        super(ModuleMetadata.builder(ID, "Texture Quality")
            .category(ModuleCategory.GRAPHICS)
            .description("OpenGL anisotropic filtering for the block atlas")
            .build());
        addNumber("anisotropy", "Anisotropy", 1, 1, 16, 1)
            .description("Sharper block textures at oblique viewing angles; OpenGL only")
            .onChange(AtlasAnisotropy::applyCurrent);
    }

    @Override protected void onEnable() { AtlasAnisotropy.applyCurrent(); }
    @Override protected void onDisable() { AtlasAnisotropy.applyCurrent(); }
}
