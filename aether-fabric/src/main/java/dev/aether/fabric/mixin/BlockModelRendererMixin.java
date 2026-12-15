package dev.aether.fabric.mixin;

import dev.aether.module.impl.graphics.ClearGlassModule;
import net.minecraft.block.Block;
import net.minecraft.block.BlockStainedGlass;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockModelRenderer;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clear Glass: block quads reach the buffer through {@code WorldRenderer.addVertexData(int[])}.
 * Each vertex is 7 ints: x, y, z, colour, u, v, normal; the colour is index 3 and its alpha byte
 * is the top byte (the same byte {@code putColorMultiplier} keeps with its 0xFF000000 mask).
 * <p>
 * This mixin records the block being drawn at the head of both {@code renderModel} overloads,
 * then, for stained glass only, copies the quad data and scales that alpha byte while the module
 * is on. Everything else is passed through unchanged.
 */
@Mixin(BlockModelRenderer.class)
public abstract class BlockModelRendererMixin {

    @Unique private Block aether$block;

    @Inject(
        method = "renderModel(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/resources/model/IBakedModel;Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/BlockPos;Lnet/minecraft/client/renderer/WorldRenderer;)Z",
        at = @At("HEAD"), require = 1
    )
    private void aether$captureBlock5(IBlockAccess world, IBakedModel model, IBlockState state, BlockPos pos,
                                      WorldRenderer renderer, CallbackInfoReturnable<Boolean> cir) {
        aether$block = state == null ? null : state.getBlock();
    }

    @Inject(
        method = "renderModel(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/client/resources/model/IBakedModel;Lnet/minecraft/block/state/IBlockState;Lnet/minecraft/util/BlockPos;Lnet/minecraft/client/renderer/WorldRenderer;Z)Z",
        at = @At("HEAD"), require = 1
    )
    private void aether$captureBlock6(IBlockAccess world, IBakedModel model, IBlockState state, BlockPos pos,
                                      WorldRenderer renderer, boolean ambientOcclusion,
                                      CallbackInfoReturnable<Boolean> cir) {
        aether$block = state == null ? null : state.getBlock();
    }

    @Redirect(
        method = {"renderModelStandardQuads", "renderModelAmbientOcclusionQuads"},
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/WorldRenderer;addVertexData([I)V"
        ),
        require = 1
    )
    private void aether$glassAlpha(WorldRenderer renderer, int[] data) {
        float factor = ClearGlassModule.opacityFactor();
        if (data != null && aether$block instanceof BlockStainedGlass && factor != 1.0F) {
            int alpha = Math.round(255.0F * factor);
            if (alpha < 0) alpha = 0;
            if (alpha > 255) alpha = 255;
            int[] tinted = data.clone();
            for (int i = 3; i < tinted.length; i += 7) {
                tinted[i] = (tinted[i] & 0x00FFFFFF) | (alpha << 24);
            }
            renderer.addVertexData(tinted);
            return;
        }
        renderer.addVertexData(data);
    }
}
