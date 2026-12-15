package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.AetherModuleEffects;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ParticlesModule;
import net.minecraft.client.particle.EffectRenderer;
import net.minecraft.client.particle.EntityFX;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Prevents newly spawned visual particles when the Particles module disables them. */
@Mixin(EffectRenderer.class)
public abstract class EffectRendererMixin {
    @Inject(method = "addEffect", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$filterParticles(EntityFX particle, CallbackInfo ci) {
        AbstractModule module = AetherModuleEffects.setting(ParticlesModule.ID);
        if (module != null && module.isEnabled() && module.boolValue("disabled", false)) ci.cancel();
    }
}
