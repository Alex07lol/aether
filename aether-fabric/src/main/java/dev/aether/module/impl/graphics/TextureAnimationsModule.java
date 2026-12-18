package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Controls vanilla animated block sprites in the texture atlas. */
public final class TextureAnimationsModule extends AbstractModule {
    public static final String ID = "texture_animations";

    public TextureAnimationsModule() {
        super(ModuleMetadata.builder(ID, "Texture Animations")
            .category(ModuleCategory.GRAPHICS)
            .description("Pause selected animated block textures")
            .build());
        addBool("water", "Water Animation", true);
        addBool("lava", "Lava Animation", true);
        addBool("fire", "Fire Animation", true);
        addBool("portal", "Portal Animation", true);
        addBool("other", "Other Atlas Animations", true)
            .description("Animate other block and item sprites, excluding the clock and compass");
    }
}
