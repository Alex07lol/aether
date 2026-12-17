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
            return Math.max(1, Math.min(5, module.intValue("speed", 1)));
        }
        return original;
    }
}
