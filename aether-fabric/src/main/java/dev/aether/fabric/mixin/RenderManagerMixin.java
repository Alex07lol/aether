package dev.aether.fabric.mixin;

import dev.aether.module.impl.performance.EntityCullingModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies {@link EntityCullingModule} to the entity render path: an entity the module rejects is
 * reported as not drawn, so its model, name tag and equipment are all skipped.
 */
@Mixin(RenderManager.class)
public abstract class RenderManagerMixin {

    @Inject(method = "doRenderEntity", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$cullEntity(Entity entity, double x, double y, double z, float entityYaw,
                                   float partialTicks, boolean forceSpawn,
                                   CallbackInfoReturnable<Boolean> info) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        if (EntityCullingModule.shouldCull(entity, mc.getRenderViewEntity())) {
            info.setReturnValue(Boolean.FALSE);
        }
    }
}
