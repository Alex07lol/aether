package dev.aether.fabric.performance;

import dev.aether.fabric.mixin.BakedQuadAccessor;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.ModelMemoryModule;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.IRegistry;
import net.minecraft.client.resources.model.ModelResourceLocation;

/** Deduplicates vertex arrays during the model reload; no lookup table remains afterwards. */
public final class ModelMemory {
    private ModelMemory() {}

    public static void deduplicate(IRegistry<ModelResourceLocation, IBakedModel> registry) {
        AbstractModule module = AbstractModule.getModule(ModelMemoryModule.ID);
        if (module == null || !module.isEnabled() || registry == null) return;
        Map<VertexKey, int[]> canonical = new HashMap<VertexKey, int[]>();
        IdentityHashMap<BakedQuad, Boolean> visited = new IdentityHashMap<BakedQuad, Boolean>();
        Stats stats = new Stats();
        for (IBakedModel model : registry) {
            if (model == null || model.getClass() != SimpleBakedModel.class) continue;
            share(model.getGeneralQuads(), canonical, visited, stats);
            for (EnumFacing side : EnumFacing.values()) {
                share(model.getFaceQuads(side), canonical, visited, stats);
            }
        }
        System.out.println("[Aether][model-memory] quads=" + visited.size()
            + " shared=" + stats.shared + " estimatedBytesSaved=" + stats.saved);
    }

    private static void share(List<BakedQuad> quads, Map<VertexKey, int[]> canonical,
                              IdentityHashMap<BakedQuad, Boolean> visited, Stats stats) {
        if (quads == null) return;
        for (BakedQuad quad : quads) {
            if (quad == null || visited.put(quad, Boolean.TRUE) != null) continue;
            int[] data = quad.getVertexData();
            if (data == null || data.length == 0) continue;
            VertexKey key = new VertexKey(data);
            int[] existing = canonical.get(key);
            if (existing == null) {
                canonical.put(key, data);
            } else if (existing != data) {
                ((BakedQuadAccessor) quad).aether$setVertexData(existing);
                stats.shared++;
                // Estimate includes a 16-byte array header and 4 bytes per element, not alignment.
                stats.saved += 16L + 4L * data.length;
            }
        }
    }

    private static final class Stats {
        private int shared;
        private long saved;
    }

    private static final class VertexKey {
        private final int[] data;
        private final int hash;

        private VertexKey(int[] data) {
            this.data = data;
            this.hash = Arrays.hashCode(data);
        }

        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            return other instanceof VertexKey && Arrays.equals(data, ((VertexKey) other).data);
        }
    }
}
