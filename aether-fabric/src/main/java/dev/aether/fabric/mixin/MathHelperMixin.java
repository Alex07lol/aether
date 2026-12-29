package dev.aether.fabric.mixin;

import dev.aether.module.impl.performance.FastMathModule;
import net.minecraft.util.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MathHelper.class)
public abstract class MathHelperMixin {

    @Inject(method = "sin(F)F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aether$fastSin(float value, CallbackInfoReturnable<Float> cir) {
        if (FastMathModule.isFastMathActive()) {
            cir.setReturnValue(FastMathModule.sin(value));
        }
    }

    @Inject(method = "cos(F)F", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aether$fastCos(float value, CallbackInfoReturnable<Float> cir) {
        if (FastMathModule.isFastMathActive()) {
            cir.setReturnValue(FastMathModule.cos(value));
        }
    }

    @Inject(method = "atan2(DD)D", at = @At("HEAD"), cancellable = true, require = 0)
    private static void aether$fastAtan2(double y, double x, CallbackInfoReturnable<Double> cir) {
        if (FastMathModule.isFastMathActive()) {
            cir.setReturnValue(FastMathModule.atan2(y, x));
        }
    }
}
