package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.effect.LeafCulling;
import dev.aether.module.impl.graphics.ClearGlassModule;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLeavesBase;
import net.minecraft.block.BlockStainedGlass;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockModelRenderer;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clear Glass: block quads reach the buffer through {@code WorldRenderer.addVertexData(int[])}.
 * Each vertex is 7 ints: x, y, z, colour, u, v, normal; the colour is index 3 and its alpha byte
 * is the top byte (the same byte {@code putColorMultiplier} keeps with its 0xFF000000 mask).
 * <p>
 * Read the block argument directly so parallel chunk workers never share block state.
 */
@Mixin(BlockModelRenderer.class)
public abstract class BlockModelRendererMixin {

    @Inject(
        method = "renderModel(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/resources/model/IBakedModel;Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/BlockPos;Lnet/minecraft/client/renderer/WorldRenderer;Z)Z",
        at = @At("HEAD"), cancellable = true, require = 1
    )
    private void aether$skipEnclosedLeaves(IBlockAccess world, IBakedModel model, IBlockState state, BlockPos pos,
                                      WorldRenderer renderer, boolean checkSides,
                                      CallbackInfoReturnable<Boolean> cir) {
        int result = dev.aether.fabric.performance.TerrainMesher.emit(world, model, state, pos, renderer, checkSides);
        if (result >= 0) {
            cir.setReturnValue(result == 1);
            return;
        }
        if (world != null && pos != null && state != null && state.getBlock() instanceof BlockLeavesBase
            && LeafCulling.mode() == LeafCulling.ENCLOSED && LeafCulling.isEnclosed(world, pos)) {
            if (UiProbe.HOOKS) UiProbe.hit("enclosed block skipped");
            cir.setReturnValue(Boolean.FALSE);
        }
    }

    @Redirect(
        method = {"renderModelStandardQuads", "renderModelAmbientOcclusionQuads"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/WorldRenderer;addVertexData([I)V"
        ),
        require = 1
    )
    private void aether$glassAlpha(WorldRenderer renderer, int[] data, @Local(argsOnly = true) Block block,
            @Local(argsOnly = true) IBlockAccess world, @Local(argsOnly = true) BlockPos pos) {
        int[] original = data;
        data = dev.aether.fabric.graphics.PackCtm.apply(block, world, pos, data);
        if (data == original && (block == net.minecraft.init.Blocks.glass || block == net.minecraft.init.Blocks.stained_glass))
            data = dev.aether.module.impl.graphics.ConnectedGlassModule.connect(world, pos, data);
        if (!(block instanceof BlockStainedGlass)) {
            renderer.addVertexData(data);
            return;
        }
        float factor = ClearGlassModule.opacityFactor();
        if (data != null && factor != 1.0F) {
            int alpha = Math.round(255.0F * factor);
            if (alpha < 0) alpha = 0;
            if (alpha > 255) alpha = 255;
            int[] tinted = data == original ? data.clone() : data;
            for (int i = 3; i < tinted.length; i += 7) {
                tinted[i] = (tinted[i] & 0x00FFFFFF) | (alpha << 24);
            }
            renderer.addVertexData(tinted);
            return;
        }
        renderer.addVertexData(data);
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(
        method="renderModel(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/resources/model/IBakedModel;Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/BlockPos;Lnet/minecraft/client/renderer/WorldRenderer;Z)Z",
        at=@At("HEAD"),argsOnly=true,require=1)
    private IBakedModel aether$grass(IBakedModel model,IBlockAccess world,IBakedModel original,
                                     IBlockState state,BlockPos pos,WorldRenderer renderer,boolean check) {
        return state.getBlock()==net.minecraft.init.Blocks.grass ?
            dev.aether.fabric.graphics.TerrainDetails.model(model,world,pos) : model;
    }
}
