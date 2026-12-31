package dev.aether.fabric.mixin;

import dev.aether.fabric.cosmetic.SharedCapes;
import dev.aether.fabric.cosmetic.LocalLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.util.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep the vanilla texture when no shared or local cape is available. */
@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
    @Inject(method = "getLocationCape", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$cape(CallbackInfoReturnable<ResourceLocation> result) {
        ResourceLocation cape = SharedCapes.override((AbstractClientPlayer) (Object) this);
        if (cape != null) result.setReturnValue(cape);
    }

    @Inject(method = "getLocationSkin()Lnet/minecraft/util/ResourceLocation;", at = @At("HEAD"), cancellable = true)
    private void aether$skin(CallbackInfoReturnable<ResourceLocation> result) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || (Object) this != mc.thePlayer) return;
        ResourceLocation skin = LocalLooks.SKIN.texture(mc);
        if (skin != null) result.setReturnValue(skin);
    }
}
