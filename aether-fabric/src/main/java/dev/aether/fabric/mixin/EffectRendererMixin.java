package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.performance.ParticleCull;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ParticleDetailsModule;
import dev.aether.module.impl.graphics.ParticleModifierModule;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityCrit2FX;
import net.minecraft.client.particle.EntityCritFX;
import net.minecraft.client.particle.EntityExplodeFX;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.client.particle.EntityFirework;
import net.minecraft.client.particle.EntityFlameFX;
import net.minecraft.client.particle.EntityHugeExplodeFX;
import net.minecraft.client.particle.EntityLargeExplodeFX;
import net.minecraft.client.particle.EntityPortalFX;
import net.minecraft.client.particle.EntityRainFX;
import net.minecraft.client.particle.EntityReddustFX;
import net.minecraft.client.particle.EntitySmokeFX;
import net.minecraft.entity.Entity;
import net.minecraft.util.EnumParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Iterator;
import java.util.List;

/** Discard disabled particle families and particles beyond the render distance. */
@Mixin(EffectRenderer.class)
public abstract class EffectRendererMixin {
    @Shadow private List<EntityFX>[][] fxLayers;
    @Shadow public abstract void emitParticleAtEntity(Entity entityHit, EnumParticleTypes particleTypes);
    @Unique private boolean aether$multiplyingHitParticles;

    @Inject(method = "emitParticleAtEntity(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/EnumParticleTypes;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$multiplyHitParticles(Entity entityHit, EnumParticleTypes particleTypes, CallbackInfo ci) {
        if (aether$multiplyingHitParticles || entityHit == null || particleTypes == null) return;
        AbstractModule module = AbstractModule.getModule(ParticleModifierModule.ID);
        if (module == null || !module.isEnabled()) return;
        int extra = 0;
        if (particleTypes == EnumParticleTypes.CRIT) {
            if (!module.boolValue("showCriticals", true)) {
                ci.cancel();
                return;
            }
            extra = Math.max(0, Math.min(9, module.intValue("critMultiplier", 1) - 1));
        } else if (particleTypes == EnumParticleTypes.CRIT_MAGIC) {
            if (!module.boolValue("showSharpness", true)) {
                ci.cancel();
                return;
            }
            extra = Math.max(0, Math.min(9, module.intValue("sharpnessMultiplier", 1) - 1));
        }
        if (extra > 0) {
            aether$multiplyingHitParticles = true;
            try {
                for (int i = 0; i < extra; i++) {
                    emitParticleAtEntity(entityHit, particleTypes);
                }
            } finally {
                aether$multiplyingHitParticles = false;
            }
        }
    }

    @Inject(method = "addEffect(Lnet/minecraft/client/particle/EntityFX;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$filterParticle(EntityFX effect, CallbackInfo ci) {
        if (UiProbe.HOOKS) UiProbe.hit("particle spawn hook");
        if (ParticleCull.shouldCullRender(effect)) {
            ci.cancel();
            return;
        }
        if ((effect instanceof EntitySmokeFX || effect instanceof EntityRainFX || effect instanceof EntityPortalFX)
                && dev.aether.module.impl.performance.AdaptiveModule.skipAmbient()) {
            ci.cancel();
            return;
        }
        AbstractModule module = AbstractModule.getModule(ParticleDetailsModule.ID);
        if (module == null || !module.isEnabled() || effect == null) return;
        int maxParticles = module.intValue("maxParticles", 0);
        if (maxParticles > 0 && fxLayers != null) {
            int total = 0;
            for (int layer = 0; layer < fxLayers.length; layer++) {
                if (fxLayers[layer] == null) continue;
                for (int alpha = 0; alpha < fxLayers[layer].length; alpha++) {
                    if (fxLayers[layer][alpha] != null) {
                        total += fxLayers[layer][alpha].size();
                    }
                }
            }
            if (total >= maxParticles) {
                ci.cancel();
                return;
            }
        }
        String setting = null;
        if (effect instanceof EntitySmokeFX) setting = "smoke";
        else if (effect instanceof EntityFlameFX) setting = "flame";
        else if (effect instanceof EntityPortalFX) setting = "portal";
        else if (effect instanceof EntityReddustFX) setting = "redstone";
        else if (effect instanceof EntityExplodeFX || effect instanceof EntityLargeExplodeFX
            || effect instanceof EntityHugeExplodeFX) setting = "explosions";
        else if (effect instanceof EntityFirework.SparkFX || effect instanceof EntityFirework.OverlayFX
            || effect instanceof EntityFirework.StarterFX) setting = "fireworks";
        else if (effect instanceof EntityRainFX) setting = "rain";
        if (setting != null && !module.boolValue(setting, true)) ci.cancel();
    }

    /**
     * Particle distance cull: after an effect list ticks, drop particles that moved beyond the
     * module's draw distance. The list is the live layer list, so removed particles stop drawing
     * on the next frame. No render hook is touched, which keeps Astatine's particle cull mixin
     * free of conflicts.
     */
    @Inject(method = "updateEffectAlphaLayer(Ljava/util/List;)V", at = @At("TAIL"), require = 1)
    private void aether$pruneFarParticles(List<EntityFX> particles, CallbackInfo ci) {
        if (particles == null || particles.isEmpty() || !ParticleCull.isRenderCullEnabled()) {
            return;
        }
        Iterator<EntityFX> iterator = particles.iterator();
        while (iterator.hasNext()) {
            EntityFX particle = iterator.next();
            if (ParticleCull.shouldCullRender(particle)) {
                particle.setDead();
                iterator.remove();
            }
        }
    }
}
