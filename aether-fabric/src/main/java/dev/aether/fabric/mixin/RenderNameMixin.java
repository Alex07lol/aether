package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NameTagModule;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Controls vanilla overhead labels without adding health or combat information. */
@Mixin(Render.class)
public abstract class RenderNameMixin {
    @Inject(method = "renderLivingLabel", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideName(Entity entity, String name, double x, double y, double z,
                                 int maxDistance, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(NameTagModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        if (!module.boolValue("show", false)) {
            ci.cancel();
            return;
        }
        if (module.boolValue("hideSneaking", true) && entity instanceof EntityPlayer
            && ((EntityPlayer) entity).isSneaking()) {
            ci.cancel();
        }
    }

    /** Scales the overhead label by the Name Tag scale setting. */
    @Redirect(
        method = "renderLivingLabel",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;scale(FFF)V"),
        require = 1
    )
    private void aether$nameScale(float x, float y, float z) {
        AbstractModule module = AbstractModule.getModule(NameTagModule.ID);
        float scale = module != null && module.isEnabled()
            ? module.intValue("scale", 100) / 100.0F : 1.0F;
        GlStateManager.scale(x * scale, y * scale, z * scale);
    }
}
