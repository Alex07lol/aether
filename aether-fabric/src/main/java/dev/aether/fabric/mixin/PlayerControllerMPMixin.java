package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.HitEffects;
import dev.aether.module.impl.hud.HudTextModule;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forwards player attacks to the Hit Effects module. */
@Mixin(PlayerControllerMP.class)
public abstract class PlayerControllerMPMixin {

    @Inject(method = "attackEntity", at = @At("HEAD"), require = 1)
    private void aether$hitEffects(EntityPlayer player, Entity target, CallbackInfo ci) {
        HitEffects.onAttack(target);
        HudTextModule.onAttack(target);
    }
}
