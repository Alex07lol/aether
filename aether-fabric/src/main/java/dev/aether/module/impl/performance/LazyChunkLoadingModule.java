package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Spreads distant chunk updates across multiple frames to prevent load spikes. */
public final class LazyChunkLoadingModule extends AbstractModule {

    public static final String ID = "lazy_chunk_loading";

    public LazyChunkLoadingModule() {
        super(ModuleMetadata.builder(ID, "Lazy Chunk Loading")
            .category(ModuleCategory.PERFORMANCE)
            .description("Spreads distant chunk uploads across frames without delaying nearby edits")
            .build());
    }
}
