package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.LeafCulling;
import net.minecraft.block.Block;
import net.minecraft.block.BlockLeavesBase;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Leaf Culling hook on the shared leaf face test. Vanilla's chunk builder and Astatine's
 * terrain section builder both call this method, so one hook covers OpenGL and Vulkan.
 */
@Mixin(BlockLeavesBase.class)
public abstract class LeafCullingMixin {

    @Inject(
        method = "shouldSideBeRendered(Lnet/minecraft/world/IBlockAccess;Lnet/minecraft/util/BlockPos;Lnet/minecraft/util/EnumFacing;)Z",
        at = @At("HEAD"),
        cancellable = true,
        require = 1
    )
    private void aether$cullLeafFace(IBlockAccess world, BlockPos pos, EnumFacing side,
                                     CallbackInfoReturnable<Boolean> cir) {
        if (LeafCulling.shouldHideFace((Block)(Object)this, world, pos, side)) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
