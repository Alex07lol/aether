package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ParticleDetailsModule;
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
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Discard disabled particle families before they enter the renderer's active lists. */
@Mixin(EffectRenderer.class)
public abstract class EffectRendererMixin {
    @Inject(method = "addEffect(Lnet/minecraft/client/particle/EntityFX;)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$filterParticle(EntityFX effect, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(ParticleDetailsModule.ID);
        if (module == null || !module.isEnabled() || effect == null) return;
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
        else if (effect instanceof EntityCritFX || effect instanceof EntityCrit2FX) setting = "critical";
        if (setting != null && !module.boolValue(setting, true)) ci.cancel();
    }
}
