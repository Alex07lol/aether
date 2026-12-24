package dev.aether.fabric.mixin;

import dev.aether.fabric.performance.TickCullAccess;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Safe cheap tick for an off-screen living entity. It carries the server position/rotation
 * interpolation and the walking/body-yaw animation state that the renderer reads, without
 * running AI, movement, potion effects, sounds or other full-tick logic.
 */
@Mixin(EntityLivingBase.class)
public abstract class EntityLivingBaseTickCullMixin implements TickCullAccess {

    @Shadow protected int newPosRotationIncrements;
    @Shadow protected double newPosX;
    @Shadow protected double newPosY;
    @Shadow protected double newPosZ;
    @Shadow protected double newRotationYaw;
    @Shadow protected double newRotationPitch;
    @Shadow protected int recentlyHit;

    @Unique private int aether$drawnPass;

    @Override
    public boolean aether$hasRecentHit() {
        return recentlyHit > 0;
    }

    @Override
    public int aether$drawnPass() {
        return aether$drawnPass;
    }

    @Override
    public void aether$setDrawnPass(int pass) {
        aether$drawnPass = pass;
    }

    @Override
    public void aether$cheapTick() {
        EntityLivingBase self = (EntityLivingBase) (Object) this;
        self.prevDistanceWalkedModified = self.distanceWalkedModified;
        self.prevPosX = self.posX;
        self.prevPosY = self.posY;
        self.prevPosZ = self.posZ;
        self.prevSwingProgress = self.swingProgress;
        self.prevRenderYawOffset = self.renderYawOffset;
        self.prevRotationYawHead = self.rotationYawHead;
        self.prevCameraPitch = self.cameraPitch;
        self.prevLimbSwingAmount = self.limbSwingAmount;
        if (self.hurtResistantTime > 0) {
            self.hurtResistantTime--;
        }
        self.extinguish();

        if (newPosRotationIncrements > 0) {
            double x = self.posX + (newPosX - self.posX) / (double) newPosRotationIncrements;
            double y = self.posY + (newPosY - self.posY) / (double) newPosRotationIncrements;
            double z = self.posZ + (newPosZ - self.posZ) / (double) newPosRotationIncrements;
            double yawDelta = MathHelper.wrapAngleTo180_double(newRotationYaw - (double) self.rotationYaw);
            self.rotationYaw = (float) ((double) self.rotationYaw + yawDelta / (double) newPosRotationIncrements);
            self.rotationPitch = (float) ((double) self.rotationPitch
                + (newRotationPitch - (double) self.rotationPitch) / (double) newPosRotationIncrements);
            --newPosRotationIncrements;
            self.setPosition(x, y, z);
            self.rotationYaw %= 360.0F;
            self.rotationPitch %= 360.0F;
        } else {
            self.motionX *= 0.98D;
            self.motionY *= 0.98D;
            self.motionZ *= 0.98D;
        }

        double dx = self.posX - self.prevPosX;
        double dz = self.posZ - self.prevPosZ;
        double movedSquared = dx * dx + dz * dz;
        float speed = MathHelper.sqrt_double(movedSquared) * 4.0F;
        if (speed > 1.0F) {
            speed = 1.0F;
        }
        self.limbSwingAmount += (speed - self.limbSwingAmount) * 0.4F;
        self.limbSwing += self.limbSwingAmount;

        if (movedSquared > 0.0025D) {
            float travel = (float) (Math.atan2(dz, dx) * 180.0D / Math.PI) - 90.0F;
            self.renderYawOffset += MathHelper.wrapAngleTo180_float(travel - self.renderYawOffset) * 0.3F;
        }
        float twist = MathHelper.wrapAngleTo180_float(self.renderYawOffset - self.rotationYawHead);
        if (twist < -75.0F) {
            self.renderYawOffset = self.rotationYawHead - 75.0F;
        } else if (twist > 75.0F) {
            self.renderYawOffset = self.rotationYawHead + 75.0F;
        }
    }
}
