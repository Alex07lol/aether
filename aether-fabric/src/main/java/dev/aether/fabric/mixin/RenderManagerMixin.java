package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.effect.FreelookState;
import dev.aether.fabric.effect.HitboxRenderer;
import dev.aether.fabric.effect.NameTagRenderer;
import dev.aether.fabric.performance.EntityTickCull;
import dev.aether.module.impl.performance.EntityCullingModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies {@link EntityCullingModule} to the entity render path, records drawn entities for
 * Name Tag and Entity Tick Cull, and replaces the billboard view rotation while Freelook owns
 * the camera.
 */
@Mixin(RenderManager.class)
public abstract class RenderManagerMixin {

    @Shadow public float playerViewY;
    @Shadow public float playerViewX;

    @Inject(method = "doRenderEntity", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$cullEntity(Entity entity, double x, double y, double z, float entityYaw,
                                   float partialTicks, boolean forceSpawn,
                                   CallbackInfoReturnable<Boolean> info) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        if (UiProbe.HOOKS) UiProbe.hit("entity dispatch");
        if (EntityCullingModule.shouldCull(entity, mc.getRenderViewEntity())
                || (!forceSpawn && dev.aether.fabric.performance.ItemOcclusion.skip(entity, x, y, z, playerViewX, playerViewY))) {
            if (UiProbe.HOOKS) UiProbe.hit("entity skipped");
            info.setReturnValue(Boolean.FALSE);
            return;
        }
        NameTagRenderer.markRendered(entity);
        EntityTickCull.markDrawn(entity);
    }

    /** Hitbox: draw the outline box before the entity itself is drawn. */
    @Inject(method = "doRenderEntity", at = @At("HEAD"), require = 1)
    private void aether$hitbox(Entity entity, double x, double y, double z, float entityYaw,
                               float partialTicks, boolean forceSpawn,
                               CallbackInfoReturnable<Boolean> info) {
        HitboxRenderer.render(entity, x, y, z, partialTicks);
    }

    /**
     * Freelook billboards: vanilla derives playerViewY/X from the view entity's rotation. The
     * camera-only freelook yaw/pitch must feed the same fields so labels, particles and entity
     * billboards face the freelook camera instead of the frozen player rotation.
     */
    @Inject(method = "cacheActiveRenderInfo", at = @At("RETURN"), require = 1)
    private void aether$freelookViewRotation(CallbackInfo ci) {
        if (!FreelookState.isActive()) {
            return;
        }
        this.playerViewY = FreelookState.renderYaw();
        this.playerViewX = FreelookState.renderPitch();
    }
}
