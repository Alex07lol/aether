package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NameTagModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;

/**
 * Draws the custom overhead name tags for {@link NameTagModule}: scale, background, text colour
 * and optional armour value. Tags are billboarded to the current view the way vanilla labels
 * are, and depth testing stays on so a tag behind a wall stays hidden.
 */
public final class NameTagRenderer {

    private static final double TAG_RANGE_SQUARED = 64.0D * 64.0D;

    private NameTagRenderer() {
    }

    public static void render(Minecraft mc, float partialTicks) {
        AbstractModule module = AbstractModule.getModule(NameTagModule.ID);
        if (module == null || !module.isEnabled() || !module.boolValue("show", false)
            || mc == null || mc.theWorld == null || mc.thePlayer == null
            || mc.fontRendererObj == null) {
            return;
        }
        RenderManager manager = mc.getRenderManager();
        if (manager == null) {
            return;
        }
        EntityPlayer viewer = mc.thePlayer;
        double camX = manager.viewerPosX;
        double camY = manager.viewerPosY;
        double camZ = manager.viewerPosZ;
        float viewYaw = manager.playerViewY;
        float viewPitch = manager.playerViewX;
        float scale = 0.025F * Math.max(50, Math.min(150, module.intValue("scale", 100))) / 100.0F;
        int textColor = module.intValue("textColor", 0xFFFFFFFF);
        boolean background = module.boolValue("showBackground", true);
        int backgroundColor = module.intValue("backgroundColor", 0x6F000000);
        boolean armor = module.boolValue("showArmor", false);
        boolean hideSneaking = module.boolValue("hideSneaking", true);
        FontRenderer font = mc.fontRendererObj;

        for (Object candidate : mc.theWorld.loadedEntityList) {
            if (!(candidate instanceof EntityLivingBase)) {
                continue;
            }
            EntityLivingBase entity = (EntityLivingBase) candidate;
            if (!showsTag(entity, viewer, hideSneaking)) {
                continue;
            }
            String label = tagText(entity, armor);
            if (label == null || label.isEmpty()) {
                continue;
            }
            double dx = (entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks) - camX;
            double dy = (entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks)
                - camY + entity.height + 0.45D;
            double dz = (entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks) - camZ;
            int width = font.getStringWidth(label);

            GlStateManager.pushMatrix();
            try {
                GlStateManager.translate((float) dx, (float) dy, (float) dz);
                GlStateManager.rotate(-viewYaw, 0.0F, 1.0F, 0.0F);
                GlStateManager.rotate(viewPitch, 1.0F, 0.0F, 0.0F);
                GlStateManager.scale(-scale, -scale, scale);
                GlStateManager.disableLighting();
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
                GlStateManager.depthMask(false);
                if (background) {
                    Gui.drawRect(-width / 2 - 2, -2, width / 2 + 2, 9, backgroundColor);
                }
                GlStateManager.enableTexture2D();
                font.drawStringWithShadow(label, -width / 2.0F, 0.0F, textColor);
            } finally {
                GlStateManager.depthMask(true);
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                GlStateManager.disableBlend();
                GlStateManager.enableLighting();
                GlStateManager.popMatrix();
            }
        }
    }

    private static boolean showsTag(Entity entity, EntityPlayer viewer, boolean hideSneaking) {
        if (entity == viewer || entity.isInvisible()) {
            return false;
        }
        if (hideSneaking && entity instanceof EntityPlayer && ((EntityPlayer) entity).isSneaking()) {
            return false;
        }
        if (!(entity instanceof EntityPlayer) && !entity.hasCustomName()) {
            return false;
        }
        double dx = entity.posX - viewer.posX;
        double dy = entity.posY - viewer.posY;
        double dz = entity.posZ - viewer.posZ;
        return dx * dx + dy * dy + dz * dz <= TAG_RANGE_SQUARED;
    }

    private static String tagText(EntityLivingBase entity, boolean showArmor) {
        String name = entity.getDisplayName() == null ? entity.getName()
            : entity.getDisplayName().getFormattedText();
        if (showArmor) {
            int armorValue = entity.getTotalArmorValue();
            if (armorValue > 0) {
                name = name + " \u00A77[" + armorValue + "]";
            }
        }
        return name;
    }
}
