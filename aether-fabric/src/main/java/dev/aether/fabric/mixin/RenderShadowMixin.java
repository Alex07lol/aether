package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.EntityCullingModule;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips expensive ground-shadow raycasts for entities beyond 24 blocks when Entity Culling is enabled. */
@Mixin(Render.class)
public abstract class RenderShadowMixin {

    @Unique private static AbstractModule aether$entityCull;

    @Inject(method = "renderShadow(Lnet/minecraft/entity/Entity;DDDFF)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$cullDistantShadow(Entity entityIn, double x, double y, double z,
                                          float shadowAlpha, float partialTicks, CallbackInfo ci) {
        if (aether$entityCull == null) aether$entityCull = AbstractModule.getModule(EntityCullingModule.ID);
        if (aether$entityCull != null && aether$entityCull.isEnabled()) {
            if (x * x + y * y + z * z > 576.0D) {
                ci.cancel();
            }
        }
    }
}
