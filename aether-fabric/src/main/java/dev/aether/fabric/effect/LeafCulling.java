package dev.aether.fabric.effect;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.LeafCullingModule;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLeavesBase;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;

/** Face and block tests for {@link LeafCullingModule}. */
public final class LeafCulling {

    public static final int OFF = 0;
    public static final int FAST = 1;
    public static final int HOLLOW = 2;
    public static final int ENCLOSED = 3;

    private static final EnumFacing[] SIDES = EnumFacing.values();

    /** Astatine resolves the snapshot before handing the geometry to its native mesher. */
    public static void registerTerrainHook() {
        java.util.function.BiPredicate<IBlockAccess, BlockPos> enclosed = (world, pos) -> {
            if (mode() != ENCLOSED || !isEnclosed(world, pos)) return false;
            if (UiProbe.HOOKS) UiProbe.hit("Vulkan enclosed block skipped");
            return true;
        };
        net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put("aether:enclosed_leaf", enclosed);
    }

    private LeafCulling() {
    }

    /** Current mode constant, or {@link #OFF} when the module is off. */
    public static int mode() {
        int trees = dev.aether.fabric.graphics.VideoProfile.Option.TREES.get();
        if (trees == 2) return HOLLOW;
        if (trees == 3) return OFF;
        AbstractModule module = AbstractModule.getModule(LeafCullingModule.ID);
        if (module == null || !module.isEnabled()) {
            return OFF;
        }
        String mode = module.stringValue("mode", "Hollow");
        if ("Fast".equalsIgnoreCase(mode)) {
            return FAST;
        }
        if ("Enclosed".equalsIgnoreCase(mode)) {
            return ENCLOSED;
        }
        return HOLLOW;
    }

    /**
     * Decides whether the face of a leaf block that faces {@code neighborPos} should be hidden.
     * {@code pos} is the neighbour position, the same value vanilla passes to
     * {@code shouldSideBeRendered}.
     */
    public static boolean shouldHideFace(Block leaf, IBlockAccess world, BlockPos neighborPos, EnumFacing side) {
        int mode = mode();
        if (mode == OFF || world == null || leaf == null || neighborPos == null || side == null) {
            return false;
        }
        if (UiProbe.HOOKS) UiProbe.hit("leaf face");
        Block neighbor = world.getBlockState(neighborPos).getBlock();
        if (mode == FAST) {
            return neighbor == leaf;
        }
        if (neighbor instanceof BlockLeavesBase) {
            return true;
        }
        return mode == ENCLOSED && isEnclosed(world, neighborPos.offset(side.getOpposite()));
    }

    /** True when every side of the leaf block is another leaf block or an opaque full cube. */
    public static boolean isEnclosed(IBlockAccess world, BlockPos leavesPos) {
        if (world == null || leavesPos == null) {
            return false;
        }
        if (!(world.getBlockState(leavesPos).getBlock() instanceof BlockLeavesBase)) {
            return false;
        }
        for (EnumFacing direction : SIDES) {
            BlockPos next = leavesPos.offset(direction);
            Block neighbor = world.getBlockState(next).getBlock();
            if (!(neighbor instanceof BlockLeavesBase) && !neighbor.isOpaqueCube()) {
                return false;
            }
        }
        return true;
    }
}
