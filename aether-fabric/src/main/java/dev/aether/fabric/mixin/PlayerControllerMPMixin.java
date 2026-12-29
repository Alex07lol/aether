package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.HitEffects;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ParticleModifierModule;
import dev.aether.module.impl.hud.HudTextModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.EnumParticleTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forwards player attacks to the Hit Effects and Particle Modifier modules. */
@Mixin(PlayerControllerMP.class)
public abstract class PlayerControllerMPMixin {

    @Inject(method = "attackEntity", at = @At("HEAD"), require = 1)
    private void aether$hitEffects(EntityPlayer player, Entity target, CallbackInfo ci) {
        HitEffects.onAttack(target);
        HudTextModule.onAttack(target);
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.effectRenderer == null || target == null || player != mc.thePlayer) return;
        AbstractModule modifier = AbstractModule.getModule(ParticleModifierModule.ID);
        if (modifier == null || !modifier.isEnabled()) return;
        if (modifier.boolValue("alwaysSharpness", false) && modifier.boolValue("showSharpness", true)) {
            mc.effectRenderer.emitParticleAtEntity(target, EnumParticleTypes.CRIT_MAGIC);
        }
        if (modifier.boolValue("alwaysCriticals", false) && modifier.boolValue("showCriticals", true)) {
            mc.effectRenderer.emitParticleAtEntity(target, EnumParticleTypes.CRIT);
        }
    }
}
