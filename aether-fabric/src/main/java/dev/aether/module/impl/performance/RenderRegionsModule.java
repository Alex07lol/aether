package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.util.BlockPos;

import java.util.Comparator;
import java.util.List;

/** Enables region-based chunk batching to reduce draw call overhead. */
public final class RenderRegionsModule extends AbstractModule {

    public static final String ID = "render_regions";
    private static volatile boolean active;

    private static final Comparator<RenderChunk> REGION_ORDER = new Comparator<RenderChunk>() {
        @Override
        public int compare(RenderChunk a, RenderChunk b) {
            BlockPos pa = a.getPosition();
            BlockPos pb = b.getPosition();
            int rax = pa.getX() >> 6;
            int rbx = pb.getX() >> 6;
            if (rax != rbx) return Integer.compare(rax, rbx);
            int raz = pa.getZ() >> 6;
            int rbz = pb.getZ() >> 6;
            if (raz != rbz) return Integer.compare(raz, rbz);
            return Integer.compare(pa.getY() >> 4, pb.getY() >> 4);
        }
    };

    public RenderRegionsModule() {
        super(ModuleMetadata.builder(ID, "Render Regions")
            .category(ModuleCategory.PERFORMANCE)
            .description("Batches nearby chunk renders to reduce CPU draw-call overhead")
            .build());
    }

    @Override
    protected void onEnable() {
        active = true;
    }

    @Override
    protected void onDisable() {
        active = false;
    }

    public static void sortChunks(List<RenderChunk> chunks) {
        if (active && chunks != null && chunks.size() > 1) {
            chunks.sort(REGION_ORDER);
        }
    }
}
