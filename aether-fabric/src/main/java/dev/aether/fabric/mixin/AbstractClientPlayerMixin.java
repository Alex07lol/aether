package dev.aether.fabric.mixin;

import dev.aether.fabric.cosmetic.CapeManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Supplies the player's selected Aether cape to Minecraft's existing cape layer. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    @Inject(method = "getLocationCape", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$cape(CallbackInfoReturnable<ResourceLocation> result) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) return;
        AbstractClientPlayer player = (AbstractClientPlayer) (Object) this;
        if (!player.getUniqueID().equals(mc.thePlayer.getUniqueID())) return;
        ResourceLocation cape = CapeManager.currentTexture(mc);
        if (cape != null) result.setReturnValue(cape);
    }
}
