package dev.aether.fabric.performance;

import dev.aether.fabric.graphics.PackCtm;
import dev.aether.module.impl.performance.TerrainMesherModule;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.ChunkCache;
import net.minecraft.world.IBlockAccess;
import java.util.IdentityHashMap;
import java.util.List;

/** Mesh ordinary solid cubes on chunk workers without constructing per-quad lighting state. */
public final class TerrainMesher {
    private static final EnumFacing[] SIDES = EnumFacing.values();
    private static final int[][] FALLBACK = new int[0][];
    private static final ThreadLocal<Cache> CACHE = ThreadLocal.withInitial(Cache::new);
    private static volatile int generation;

    private TerrainMesher() {}

    public static void invalidate() { generation++; dev.aether.fabric.graphics.TerrainDetails.invalidate(); }

    private static final class Cache {
        int version = generation;
        final IdentityHashMap<IBakedModel,int[][]> faces = new IdentityHashMap<>();
        final BlockPos.MutableBlockPos neighbor = new BlockPos.MutableBlockPos();

        int[][] lookup(IBakedModel model) {
            if (version != generation) { faces.clear(); version = generation; }
            int[][] found = faces.get(model);
            if (found != null) return found;
            if (faces.size() >= 512) faces.clear();
            int[][] compiled = compile(model);
            faces.put(model, compiled);
            return compiled;
        }
    }

    private static int[][] compile(IBakedModel model) {
        if (!model.getGeneralQuads().isEmpty()) return FALLBACK;
        int[][] faces = new int[6][];
        for (int i=0; i<6; i++) {
            List<BakedQuad> list = model.getFaceQuads(SIDES[i]);
            if (list.size() != 1) return FALLBACK;
            BakedQuad quad = list.get(0);
            if (quad.hasTintIndex() || quad.getFace() != SIDES[i]) return FALLBACK;
            faces[i] = quad.getVertexData();
            if (!CubeFaces.matches(faces[i],i)) return FALLBACK;
        }
        return faces;
    }

    /** -1 delegates to vanilla, 0 means fully enclosed, 1 means geometry was emitted. */
    public static int emit(IBlockAccess world, IBakedModel model, IBlockState state,
                           BlockPos pos, WorldRenderer out, boolean checkSides) {
        int mode = TerrainMesherModule.mode();
        if (mode == 0 || !checkSides || !(world instanceof ChunkCache) || state == null
                || model == null || model.getClass() != SimpleBakedModel.class) return -1;
        Block block = state.getBlock();
        if (!block.isOpaqueCube() || !block.isFullCube() || block.hasTileEntity()
                || block.getOffsetType() != Block.EnumOffsetType.NONE) return -1;
        if (mode == 1 && Minecraft.isAmbientOcclusionEnabled() && model.isAmbientOcclusion()
                && block.getLightValue() == 0) return -1;
        Cache cache = CACHE.get();
        int[][] faces = cache.lookup(model);
        if (faces == FALLBACK) return -1;
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        int emitted = 0;
        for (int i=0; i<6; i++) {
            EnumFacing side = SIDES[i];
            BlockPos neighbor = cache.neighbor.set(x + side.getFrontOffsetX(),
                    y + side.getFrontOffsetY(), z + side.getFrontOffsetZ());
            if (!block.shouldSideBeRendered(world, neighbor, side)) continue;
            int light = block.getMixedBrightnessForBlock(world,neighbor);
            out.addVertexData(PackCtm.apply(block,world,pos,faces[i]));
            out.putBrightness4(light,light,light,light);
            out.putPosition(x,y,z);
            emitted = 1;
        }
        return emitted;
    }
}
