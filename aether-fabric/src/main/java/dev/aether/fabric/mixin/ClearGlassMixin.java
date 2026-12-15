package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ClearGlassModule;
import net.minecraft.block.BlockBreakable;
import net.minecraft.block.BlockGlass;
import net.minecraft.block.BlockStainedGlass;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Clear Glass: stops glass and stained glass faces from being drawn while the module is on.
 * The hook sits on {@code BlockBreakable.shouldSideBeRendered} and only answers for glass and
 * stained glass instances, so ice and other breakable blocks keep vanilla behaviour.
 */
@Mixin(BlockBreakable.class)
public abstract class ClearGlassMixin {

    @Inject(method = "shouldSideBeRendered", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$clearGlass(IBlockAccess worldIn, BlockPos pos, EnumFacing side,
                                   CallbackInfoReturnable<Boolean> cir) {
        Object self = this;
        if (!(self instanceof BlockGlass) && !(self instanceof BlockStainedGlass)) {
            return;
        }
        AbstractModule module = AbstractModule.getModule(ClearGlassModule.ID);
        if (module != null && module.isEnabled()) {
            cir.setReturnValue(Boolean.FALSE);
        }
    }
}
