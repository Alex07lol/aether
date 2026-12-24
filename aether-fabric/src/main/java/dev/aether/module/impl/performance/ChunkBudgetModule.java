package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Caps per-frame chunk upload time in {@code RenderGlobal.updateChunks(long)}.
 * <p>
 * Possible tradeoff: limiting chunk upload time per frame may trade slower distant
 * chunk pop-in during fast movement for reduced upload-induced frame spikes; actual
 * frame-time impact depends on scene, hardware, and render distance.
 */
public final class ChunkBudgetModule extends AbstractModule {

    public static final String ID = "chunk_budget";

    public ChunkBudgetModule() {
        super(ModuleMetadata.builder(ID, "Chunk Budget")
            .category(ModuleCategory.PERFORMANCE)
            .description("Cap per-frame chunk upload time (trades pop-in speed for frame budget)")
            .build());

        addNumber("budgetMs", "Upload Budget (ms)", 4, 1, 16, 1)
            .description("Maximum milliseconds per frame spent uploading built chunks");
    }
}
