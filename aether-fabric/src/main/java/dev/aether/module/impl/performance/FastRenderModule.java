package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Reduces OpenGL state overhead and uses fast GL hints when compatible. */
public final class FastRenderModule extends AbstractModule {

    public static final String ID = "fast_render";

    public FastRenderModule() {
        super(ModuleMetadata.builder(ID, "Fast Render")
            .category(ModuleCategory.PERFORMANCE)
            .description("Optimizes OpenGL render state hints and reduces redundant state flushes")
            .build());
    }
}
