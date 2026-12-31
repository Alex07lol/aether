package dev.aether.module.impl.performance;

import dev.aether.fabric.performance.ChunkWorkPolicy;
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

    private static final ChunkWorkPolicy WORK = new ChunkWorkPolicy();
    private static ChunkBudgetModule instance;

    public static ChunkWorkPolicy work() { return WORK; }

    public static void beginFrame() {
        ChunkBudgetModule m = instance;
        WORK.begin(m != null && m.isEnabled() && m.boolValue("async", false)
                && dev.aether.fabric.AetherFabricClient.isGlRendering() ? m.intValue("jobs", 2) : 0);
    }

    public ChunkBudgetModule() {
        super(ModuleMetadata.builder(ID, "Chunk Budget")
            .category(ModuleCategory.PERFORMANCE)
            .description("Cap per-frame chunk upload time (trades pop-in speed for frame budget)")
            .build());

        instance = this;
        addBool("async", "Async Section Rebuilds", false)
            .description("Send rebuilds beyond 10 blocks to the existing OpenGL chunk workers.");
        addNumber("jobs", "Extra Jobs Per Frame", 2, 1, 8, 1);
        addNumber("budgetMs", "Upload Budget (ms)", 4, 1, 16, 1)
            .description("Maximum milliseconds per frame spent uploading built chunks");
    }
}
