package dev.aether.fabric.mixin;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

import net.minecraft.world.IBlockAccess;
import net.minecraft.util.BlockPos;

@Mixin(net.minecraft.world.biome.BiomeColorHelper.class)
public abstract class BlendMixin {
    // Snapshot the radius before sampling so a settings edit cannot change the divisor mid-block.
    @org.spongepowered.asm.mixin.Unique
    private static final ThreadLocal<Integer> aether$radius = new ThreadLocal<>();

    @ModifyConstant(method="getColorAtPos",constant=@Constant(intValue=-1),require=2)
    private static int aether$lower(int original) {
        int radius=BLEND.get();
        aether$radius.set(radius);
        return -radius;
    }
    @ModifyConstant(method="getColorAtPos",constant=@Constant(intValue=1),require=2)
    private static int aether$upper(int original) { return aether$radius.get(); }
    @ModifyConstant(method="getColorAtPos",constant=@Constant(intValue=9),require=3)
    private static int aether$count(int original) {
        int width=2*aether$radius.get()+1;
        return width*width;
    }
    @Inject(method="getWaterColorAtPos",at=@At("HEAD"),cancellable=true,require=1)
    private static void aether$fastWater(IBlockAccess world, BlockPos pos, CallbackInfoReturnable<Integer> result) {
        if (WATER.get()==1) result.setReturnValue(world.getBiomeGenForCoords(pos).waterColorMultiplier);
    }
}
