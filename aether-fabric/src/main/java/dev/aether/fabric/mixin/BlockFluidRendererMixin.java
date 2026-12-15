package dev.aether.fabric.mixin;

import dev.aether.module.impl.graphics.ClearWaterModule;
import net.minecraft.block.BlockLiquid;
import net.minecraft.block.material.Material;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.renderer.BlockFluidRenderer;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.util.BlockPos;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clear Water: {@code BlockFluidRenderer.renderFluid} writes each fluid vertex with
 * {@code WorldRenderer.color(r, g, b, 1.0F)}. This mixin records whether the current fluid is
 * water at the head of the method and scales that alpha by the module's opacity percentage.
 * Lava and the module-off state keep the vanilla call.
 */
@Mixin(BlockFluidRenderer.class)
public abstract class BlockFluidRendererMixin {

    @Unique private boolean aether$water;

    @Inject(method = "renderFluid", at = @At("HEAD"), require = 1)
    private void aether$captureFluid(IBlockAccess world, IBlockState state, BlockPos pos,
                                     WorldRenderer renderer, CallbackInfoReturnable<Boolean> cir) {
        aether$water = state != null && state.getBlock() instanceof BlockLiquid
            && state.getBlock().getMaterial() == Material.water;
    }

    @Redirect(
        method = "renderFluid",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/WorldRenderer;color(FFFF)Lnet/minecraft/client/renderer/WorldRenderer;"
        ),
        require = 1
    )
    private WorldRenderer aether$waterAlpha(WorldRenderer renderer, float red, float green, float blue,
                                            float alpha) {
        if (aether$water) {
            float factor = ClearWaterModule.opacityFactor();
            if (factor != 1.0F) {
                return renderer.color(red, green, blue, alpha * factor);
            }
        }
        return renderer.color(red, green, blue, alpha);
    }
}
