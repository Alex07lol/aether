package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.module.ClientModule.ModuleCategory;

public final class PackTextModule extends AbstractModule {
    private static PackTextModule instance;
    public PackTextModule() {
        super(ModuleMetadata.builder("pack_text_colors", "Pack Text Colors")
                .category(ModuleCategory.GRAPHICS)
                .description("Use OptiFine or MCPatcher text.code colors for vanilla formatted text.").build());
        instance = this;
    }

    public static boolean active() { return instance != null && instance.isEnabled(); }
}
