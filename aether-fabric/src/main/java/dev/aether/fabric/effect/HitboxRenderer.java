package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.HitboxModule;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.Vec3;
import org.lwjgl.opengl.GL11;

/**
 * Draws the outline box for {@link HitboxModule}. Called from RenderManagerMixin at the head of
 * RenderManager.doRenderEntity, while the entity is about to be drawn at (x, y, z) relative to
 * the render position. The box uses the entity's bounds moved into that same space.
 * <p>
 * The GL state setup and restore copies the order vanilla uses for its debug boxes. Eye Height
 * adds a thin box at eye level and Look Vector adds a line along the entity's look direction.
 */
public final class HitboxRenderer {

    private static final int SRC_ALPHA = 770;
    private static final int ONE_MINUS_SRC_ALPHA = 771;

    private static AbstractModule cachedModule;

    private HitboxRenderer() {
    }

    public static void render(Entity entity, double x, double y, double z, float partialTicks) {
        if (!(entity instanceof EntityLivingBase)) {
            return;
        }
        AbstractModule module = cachedModule;
        if (module == null) {
            module = AbstractModule.getModule(HitboxModule.ID);
            cachedModule = module;
        }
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
        AxisAlignedBB box = entity.getEntityBoundingBox().offset(x - entity.posX, y - entity.posY,
            z - entity.posZ);
        GlStateManager.disableTexture2D();
        GlStateManager.disableLighting();
        GlStateManager.disableFog();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(SRC_ALPHA, ONE_MINUS_SRC_ALPHA, 1, 0);
        GlStateManager.depthMask(false);
        GL11.glLineWidth(Math.max(1, Math.min(5, module.intValue("lineWidth", 2))));
        RenderGlobal.drawOutlinedBoundingBox(box, red, green, blue, 255);
        if (module.boolValue("eyeHeight", false)) {
            double half = entity.width / 2.0D;
            double eye = y + entity.getEyeHeight();
            RenderGlobal.drawOutlinedBoundingBox(new AxisAlignedBB(x - half, eye - 0.01D, z - half,
                x + half, eye + 0.01D, z + half), red, green, blue, 255);
        }
        if (module.boolValue("lookVector", false)) {
            Vec3 look = entity.getLook(partialTicks);
            int lookColor = module.intValue("lookColor", 0xFF00AAFF);
            double eye = y + entity.getEyeHeight();
            Tessellator tessellator = Tessellator.getInstance();
            WorldRenderer renderer = tessellator.getWorldRenderer();
            renderer.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            renderer.pos(x, eye, z).color(lookColor >> 16 & 255, lookColor >> 8 & 255,
                lookColor & 255, lookColor >>> 24 & 255).endVertex();
            renderer.pos(x + look.xCoord * 2.0D, eye + look.yCoord * 2.0D,
                z + look.zCoord * 2.0D).color(lookColor >> 16 & 255, lookColor >> 8 & 255,
                lookColor & 255, lookColor >>> 24 & 255).endVertex();
            tessellator.draw();
        }
        GL11.glLineWidth(1.0F);
        GlStateManager.depthMask(true);
        GlStateManager.disableBlend();
        GlStateManager.enableFog();
        GlStateManager.enableLighting();
        GlStateManager.enableTexture2D();
    }
}
