package dev.aether.module.impl.graphics;

import dev.aether.fabric.graphics.GlassEdges;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.module.ClientModule.ModuleCategory;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;

public final class ConnectedGlassModule extends AbstractModule {
    private static volatile float inset;
    private static final EnumFacing[] SIDES = {EnumFacing.WEST, EnumFacing.EAST, EnumFacing.DOWN,
            EnumFacing.UP, EnumFacing.NORTH, EnumFacing.SOUTH};

    public ConnectedGlassModule() {
        super(ModuleMetadata.builder("connected_glass", "Connected Glass")
                .category(ModuleCategory.GRAPHICS)
                .description("Trim shared borders between matching glass blocks using the active pack.").build());
        addNumber("border", "Border Width (1/64 tile)", 4, 1, 12, 1)
                .onChange(() -> { if (isEnabled()) refresh(true); });
    }

    @Override protected void onEnable() { refresh(true); }
    @Override protected void onDisable() { refresh(false); }

    private void refresh(boolean on) {
        inset = on ? (Math.max(1, Math.min(12, intValue("border", 4))) + .05F) / 64F : 0;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.theWorld != null && mc.renderGlobal != null) mc.renderGlobal.loadRenderers();
    }

    public static int[] connect(IBlockAccess world, BlockPos pos, int[] data) {
        float crop = inset;
        if (crop == 0 || world == null || pos == null) return data;
        int axes = GlassEdges.axes(data);
        if (axes == 0) return data;
        IBlockState own = world.getBlockState(pos);
        int edges = 0;
        for (int side = 0; side < 6; side++) {
            if ((axes & (1 << (side / 2))) != 0 && own == world.getBlockState(pos.offset(SIDES[side])))
                edges |= 1 << side;
        }
        return GlassEdges.trim(data, edges, crop);
    }
}
