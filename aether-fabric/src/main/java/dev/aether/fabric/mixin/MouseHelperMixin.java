package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.FreelookState;
import dev.aether.fabric.input.RawMouseInput;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.hud.MouseMovementModule;
import net.minecraft.util.MouseHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Select one sample for vanilla, Freelook and the passive mouse HUD. */
@Mixin(MouseHelper.class)
public abstract class MouseHelperMixin {

    @Inject(method = "mouseXYChange", at = @At("RETURN"), require = 1)
    private void aether$freelookDelta(CallbackInfo ci) {
        MouseHelper helper = (MouseHelper) (Object) this;
        RawMouseInput.applyFallback(helper);
        FreelookState.addDelta(helper.deltaX, helper.deltaY);
        AbstractModule hud = AbstractModule.getModule(MouseMovementModule.ID);
        if (hud instanceof MouseMovementModule && hud.isEnabled()) {
            ((MouseMovementModule) hud).recordDelta(helper.deltaX, helper.deltaY);
        }
    }
}
