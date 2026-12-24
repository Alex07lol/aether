package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.AnimationModule;
import net.minecraft.entity.EntityLivingBase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Animation module: scales the arm swing progress step for every living entity. */
@Mixin(EntityLivingBase.class)
public abstract class EntityLivingBaseMixin {

    @ModifyConstant(method = "updateArmSwingProgress", constant = @Constant(intValue = 1, ordinal = 0), require = 1)
    private int aether$swingSpeed(int original) {
        AbstractModule module = AbstractModule.getModule(AnimationModule.ID);
        if (module != null && module.isEnabled()) {
            int speed = Math.max(1, Math.min(5, module.intValue("speed", 1)));
            EntityLivingBase self = (EntityLivingBase) (Object) this;
            // Vanilla's swing end shrinks with Haste; never jump past the threshold on the
            // first tick, or the swing would reset to 0 with no visible progress.
            int swingEnd = swingEnd(self);
            if (swingEnd > 1) {
                speed = Math.min(speed, swingEnd - 1);
            }
            return speed;
        }
        return original;
    }

    private static int swingEnd(EntityLivingBase entity) {
        int end = 6;
        if (entity.isPotionActive(net.minecraft.potion.Potion.digSpeed)) {
            end -= 1 + entity.getActivePotionEffect(net.minecraft.potion.Potion.digSpeed).getAmplifier();
        }
        if (entity.isPotionActive(net.minecraft.potion.Potion.digSlowdown)) {
            end += (1 + entity.getActivePotionEffect(net.minecraft.potion.Potion.digSlowdown).getAmplifier()) * 2;
        }
        return end;
    }
}
