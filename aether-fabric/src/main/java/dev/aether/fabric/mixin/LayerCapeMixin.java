package dev.aether.fabric.mixin;

import dev.aether.fabric.cosmetic.SharedCapes;
import dev.aether.fabric.cosmetic.LocalLooks;
import dev.aether.fabric.cosmetic.WavyCapeRenderer;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.entity.layers.LayerCape;
import net.minecraft.entity.player.EnumPlayerModelParts;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Use the existing animated layer once. Keep vanilla invisibility and all non-cape checks. */
@Mixin(LayerCape.class)
public abstract class LayerCapeMixin {
    @Redirect(method = "doRenderLayer(Lnet/minecraft/client/entity/AbstractClientPlayer;FFFFFFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;hasPlayerInfo()Z"))
    private boolean aether$checkProfile(AbstractClientPlayer player) {
        return player.hasPlayerInfo() || (!player.isInvisible() && SharedCapes.override(player) != null);
    }

    @Redirect(method = "doRenderLayer(Lnet/minecraft/client/entity/AbstractClientPlayer;FFFFFFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/entity/AbstractClientPlayer;isWearing(Lnet/minecraft/entity/player/EnumPlayerModelParts;)Z"))
    private boolean aether$checkCape(AbstractClientPlayer player, EnumPlayerModelParts part) {
        return player.isWearing(part) || (part == EnumPlayerModelParts.CAPE && SharedCapes.override(player) != null);
    }

    @Inject(method = "doRenderLayer(Lnet/minecraft/client/entity/AbstractClientPlayer;FFFFFFF)V", at = @At("HEAD"))
    private void aether$wings(AbstractClientPlayer player, float limb, float amount, float partial,
                              float age, float yaw, float pitch, float scale, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        if (player == mc.thePlayer && !player.isInvisible() && !player.isSpectator())
            LocalLooks.drawWings(mc, scale);
    }

    @Redirect(method = "doRenderLayer(Lnet/minecraft/client/entity/AbstractClientPlayer;FFFFFFF)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/ModelPlayer;renderCape(F)V"))
    private void aether$wave(ModelPlayer model, float unit, AbstractClientPlayer player,
                             float limb, float amount, float partial, float age, float yaw, float pitch, float scale) {
        WavyCapeRenderer.draw(model, unit, player, (player.ticksExisted + (double) partial) / 20.0, amount);
    }
}
