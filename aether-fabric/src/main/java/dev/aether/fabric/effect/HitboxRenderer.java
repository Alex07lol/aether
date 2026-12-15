package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.HitboxModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;

/**
 * Draws the outline box for {@link HitboxModule}. Called from RenderManagerMixin at the head of
 * RenderManager.doRenderEntity, while the entity is about to be drawn at (x, y, z) relative to
 * the render position. The box uses the entity's bounds moved into that same space.
 * <p>
 * The GL state setup and restore copies the order vanilla uses for its debug boxes.
 */
public final class HitboxRenderer {

    private static final int SRC_ALPHA = 770;
    private static final int ONE_MINUS_SRC_ALPHA = 771;

    private HitboxRenderer() {
    }

    public static void render(Entity entity, double x, double y, double z) {
        if (!(entity instanceof EntityLivingBase)) {
            return;
        }
        AbstractModule module = AbstractModule.getModule(HitboxModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        if (module.boolValue("playersOnly", true) && !(entity instanceof EntityPlayer)) {
            return;
        }
        int color = module.intValue("color", 0xFF00FF00);
        int red = color >> 16 & 255;
        int green = color >> 8 & 255;
        int blue = color & 255;
        AxisAlignedBB box = entity.getEntityBoundingBox().offset(x - entity.posX, y - entity.posY - entity.getYOffset(),
            z - entity.posZ);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.depthMask(false);
        RenderGlobal.drawOutlinedBoundingBox(box, red, green, blue, 255);
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableFog();
        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();
    }
}
