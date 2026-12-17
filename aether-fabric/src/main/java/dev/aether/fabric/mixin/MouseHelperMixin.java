package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.FreelookState;
import net.minecraft.util.MouseHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Publishes the frame's raw mouse delta to the Freelook camera. */
@Mixin(MouseHelper.class)
public abstract class MouseHelperMixin {

    @Inject(method = "mouseXYChange", at = @At("RETURN"), require = 1)
    private void aether$freelookDelta(CallbackInfo ci) {
        MouseHelper helper = (MouseHelper) (Object) this;
        FreelookState.addDelta(helper.deltaX, helper.deltaY);
    }
}
