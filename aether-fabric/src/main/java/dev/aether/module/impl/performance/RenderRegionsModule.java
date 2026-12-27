package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Enables region-based chunk batching to reduce draw call overhead. */
public final class RenderRegionsModule extends AbstractModule {

    public static final String ID = "render_regions";

    public RenderRegionsModule() {
        super(ModuleMetadata.builder(ID, "Render Regions")
            .category(ModuleCategory.PERFORMANCE)
            .description("Batches nearby chunk renders to reduce CPU draw-call overhead")
            .build());
    }
}
