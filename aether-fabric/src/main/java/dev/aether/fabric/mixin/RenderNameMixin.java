package dev.aether.fabric.mixin;

import dev.aether.fabric.cosmetic.AetherPresence;
import dev.aether.fabric.effect.NameTagRenderer;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NameTagModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Controls vanilla overhead labels and renders the small Aether logo next to
 * active online Aether users' usernames when vanilla nametags are drawn.
 */
@Mixin(Render.class)
public abstract class RenderNameMixin {

    @Shadow protected RenderManager renderManager;

    @Inject(method = "renderLivingLabel", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideName(Entity entity, String name, double x, double y, double z,
                                 int maxDistance, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(NameTagModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        if (!module.boolValue("show", true) || NameTagRenderer.shouldReplace(entity)) {
            ci.cancel();
        }
    }

    @Inject(method = "renderLivingLabel", at = @At("RETURN"), require = 0)
    private void aether$drawVanillaBadge(Entity entity, String name, double x, double y, double z,
                                         int maxDistance, CallbackInfo ci) {
        if (!(entity instanceof EntityPlayer) || entity.isSneaking()) return;
        if (!AetherPresence.isOnline(entity.getUniqueID())) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.fontRendererObj == null || renderManager == null) return;
        int sw = mc.fontRendererObj.getStringWidth(name);
        float scale = 0.016666668F * 1.6F;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate((float) x, (float) y + entity.height + 0.5F, (float) z);
            GlStateManager.rotate(-renderManager.playerViewY, 0.0F, 1.0F, 0.0F);
            GlStateManager.rotate(renderManager.playerViewX, 1.0F, 0.0F, 0.0F);
            GlStateManager.scale(-scale, -scale, scale);
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableTexture2D();
            AetherPresence.drawBadge(mc, -sw / 2.0F - 11.0F, 0.0F, 8.0F);
        } finally {
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.disableBlend();
            GlStateManager.enableLighting();
            GlStateManager.popMatrix();
        }
    }
}
