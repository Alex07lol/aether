package dev.aether.fabric.mixin;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import dev.aether.fabric.effect.FreelookState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freezes the local player's rotation while Freelook owns the camera. */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @Inject(method = "setAngles", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$freelookFreeze(float yaw, float pitch, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        if (FreelookState.isActive() && mc != null && (Entity) (Object) this == mc.thePlayer) {
            ci.cancel();
        }
    }

    @ModifyVariable(method="isInRangeToRenderDist", at=@At("HEAD"),argsOnly=true,require=1)
    private double aether$distance(double squared) {
        int percent=DISTANCE.get();
        return squared*10000.0/(percent*percent);
    }
}
