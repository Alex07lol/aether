package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.FreelookState;
import net.minecraft.client.renderer.ActiveRenderInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Particle billboards read the rotation fields computed by ActiveRenderInfo.updateRenderInfo.
 * During Freelook the rendering rotation must follow the freelook camera, not the frozen player
 * rotation. Gameplay ray tracing uses the player entity directly, so it is unchanged.
 */
@Mixin(ActiveRenderInfo.class)
public abstract class ActiveRenderInfoMixin {

    @Shadow private static float rotationX;
    @Shadow private static float rotationXZ;
    @Shadow private static float rotationZ;
    @Shadow private static float rotationYZ;
    @Shadow private static float rotationXY;

    @Inject(method = "updateRenderInfo", at = @At("RETURN"), require = 1)
    private static void aether$freelookParticleRotation(EntityPlayer player, boolean thirdPerson,
                                                        CallbackInfo ci) {
        if (!FreelookState.isActive() || player == null) {
            return;
        }
        int flip = thirdPerson ? 1 : 0;
        float pitch = FreelookState.renderPitch();
        float yaw = FreelookState.renderYaw();
        float yawRad = yaw * (float) Math.PI / 180.0F;
        float pitchRad = pitch * (float) Math.PI / 180.0F;
        float factor = (float) (1 - flip * 2);
        rotationX = MathHelper.cos(yawRad) * factor;
        rotationZ = MathHelper.sin(yawRad) * factor;
        rotationYZ = -rotationZ * MathHelper.sin(pitchRad) * factor;
        rotationXY = rotationX * MathHelper.sin(pitchRad) * factor;
        rotationXZ = MathHelper.cos(pitchRad);
    }
}
