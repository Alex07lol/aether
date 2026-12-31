package dev.aether.fabric.mixin;

import dev.aether.module.impl.graphics.ProjectileTrailModule;
import net.minecraft.entity.projectile.EntityThrowable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntityThrowable.class)
public abstract class EntityThrowableTrailMixin {
    @Inject(method = "onUpdate", at = @At("RETURN"), require = 0)
    private void aether$trail(CallbackInfo ci) {
        ProjectileTrailModule.sample((EntityThrowable)(Object)this);
    }
}
