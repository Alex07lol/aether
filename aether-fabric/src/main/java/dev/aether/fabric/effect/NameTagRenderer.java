package dev.aether.fabric.effect;

import dev.aether.fabric.cosmetic.AetherPresence;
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
import net.minecraft.scoreboard.Team;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Draws the custom overhead name tags for {@link NameTagModule}. Only entities drawn through
 * the normal entity renderer in the current world pass are considered, so Entity Culling and
 * other render skips never leave a floating label behind. Visibility follows vanilla
 * RendererLivingEntity.canRenderName and Render.renderName rules, with the module's own
 * third-person self tag, player tag hiding and sneaking option layered on top.
 */
public final class NameTagRenderer {

    private static final double TAG_RANGE = 64.0D;
    private static final double SNEAKING_RANGE = 32.0D;
    private static final float VANILLA_SCALE = 0.016666668F * 1.6F;
    private static final Set<Entity> DRAWN =
        Collections.newSetFromMap(new IdentityHashMap<Entity, Boolean>());
    private static AbstractModule cachedModule;

    private NameTagRenderer() {
    }

    private static AbstractModule module() {
        AbstractModule m = cachedModule;
        if (m == null) {
            m = AbstractModule.getModule(NameTagModule.ID);
            cachedModule = m;
        }
        return m;
    }

    /** Called at the start of every world render pass. */
    public static void beginFrame() {
        if (!DRAWN.isEmpty()) DRAWN.clear();
    }

    /** Called by RenderManagerMixin after Entity Culling allowed the entity through. */
    public static void markRendered(Entity entity) {
        if (entity == null) return;
        AbstractModule m = module();
        if (m != null && m.isEnabled()) {
            DRAWN.add(entity);
        }
    }

    /** True when the module is enabled and replacing vanilla labels with its own style. */
    public static boolean shouldReplace(Entity entity) {
        AbstractModule module = module();
        if (module == null || !module.isEnabled() || !module.boolValue("show", true)) {
            return false;
        }
        if (!(entity instanceof EntityLivingBase)) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return false;
        }
        EntityPlayer viewer = mc.thePlayer;
        return DRAWN.contains(entity) && showsTag((EntityLivingBase) entity, viewer, module);
    }

    public static void render(Minecraft mc, float partialTicks) {
        AbstractModule module = module();
        if (module == null || !module.isEnabled() || !module.boolValue("show", true)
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
        float scale = VANILLA_SCALE * Math.max(50, Math.min(150, module.intValue("scale", 100))) / 100.0F;
        int opacity = Math.max(0, Math.min(255, module.intValue("opacity", 255)));
        int textColor = applyOpacity(module.intValue("textColor", 0xFFFFFFFF), opacity);
        int backgroundColor = applyOpacity(module.intValue("backgroundColor", 0x6F000000), opacity);
        boolean background = module.boolValue("showBackground", true);
        boolean armor = module.boolValue("showArmor", false);
        int yOffset = module.intValue("yOffset", 0);
        FontRenderer font = mc.fontRendererObj;

        for (Object candidate : mc.theWorld.loadedEntityList) {
            if (!(candidate instanceof EntityLivingBase)) {
                continue;
            }
            EntityLivingBase entity = (EntityLivingBase) candidate;
            if (!DRAWN.contains(entity) || !showsTag(entity, viewer, module)) {
                continue;
            }
            String label = tagText(entity, armor);
            if (label == null || label.isEmpty()) {
                continue;
            }
            double dx = (entity.lastTickPosX + (entity.posX - entity.lastTickPosX) * partialTicks) - camX;
            double dy = (entity.lastTickPosY + (entity.posY - entity.lastTickPosY) * partialTicks)
                - camY + entity.height + 0.5D;
            double dz = (entity.lastTickPosZ + (entity.posZ - entity.lastTickPosZ) * partialTicks) - camZ;
            int textWidth = font.getStringWidth(label);
            boolean showBadge = entity instanceof EntityPlayer && AetherPresence.isOnline(entity.getUniqueID());
            int totalWidth = textWidth + (showBadge ? 10 : 0);

            GlStateManager.pushMatrix();
            try {
                GlStateManager.translate((float) dx, (float) dy, (float) dz);
                GlStateManager.rotate(-viewYaw, 0.0F, 1.0F, 0.0F);
                GlStateManager.rotate(viewPitch, 1.0F, 0.0F, 0.0F);
                GlStateManager.scale(-scale, -scale, scale);
                GlStateManager.translate(0.0F, -(float) yOffset, 0.0F);
                GlStateManager.disableLighting();
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
                GlStateManager.depthMask(false);
                if (background) {
                    Gui.drawRect(-totalWidth / 2 - 2, -2, totalWidth / 2 + 2, 9, backgroundColor);
                }
                GlStateManager.enableTexture2D();
                GlStateManager.depthMask(true);
                float startX = -totalWidth / 2.0F;
                if (showBadge) {
                    AetherPresence.drawBadge(mc, startX, 0.0F, 8.0F);
                    startX += 10.0F;
                }
                font.drawStringWithShadow(label, startX, 0.0F, textColor);
            } finally {
                GlStateManager.depthMask(true);
                GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                GlStateManager.disableBlend();
                GlStateManager.enableLighting();
                GlStateManager.popMatrix();
            }
        }
    }

    private static int applyOpacity(int color, int opacity) {
        int alpha = ((color >>> 24) & 0xFF) * opacity / 255;
        return (alpha << 24) | (color & 0xFFFFFF);
    }

    /**
     * Visibility rules for a custom label. Mirrors vanilla RendererLivingEntity.canRenderName
     * for other players with a scoreboard team and for ordinary living entities, plus the
     * module's self-tag and player-tag options.
     */
    private static boolean showsTag(EntityLivingBase entity, EntityPlayer viewer, AbstractModule module) {
        if (entity == viewer) {
            return module.boolValue("selfThirdPerson", true)
                && Minecraft.getMinecraft().gameSettings.thirdPersonView != 0
                && Minecraft.isGuiEnabled()
                && entity.riddenByEntity == null
                && !entity.isInvisibleToPlayer(viewer)
                && !(module.boolValue("hideSneaking", false) && entity.isSneaking());
        }
        if (module.boolValue("disablePlayerTags", false) && entity instanceof EntityPlayer) {
            return false;
        }
        if (module.boolValue("hideSneaking", false) && entity instanceof EntityPlayer
            && entity.isSneaking()) {
            return false;
        }
        if (!(entity instanceof EntityPlayer) && !entity.hasCustomName()) {
            return false;
        }
        if (!vanillaCanRenderName(entity, viewer)) {
            return false;
        }
        double range = entity.isSneaking() ? SNEAKING_RANGE : TAG_RANGE;
        double dx = entity.posX - viewer.posX;
        double dy = entity.posY - viewer.posY;
        double dz = entity.posZ - viewer.posZ;
        return dx * dx + dy * dy + dz * dz <= range * range;
    }

    private static boolean vanillaCanRenderName(EntityLivingBase entity, EntityPlayer viewer) {
        if (entity instanceof EntityPlayer && entity != viewer) {
            Team team = entity.getTeam();
            Team viewerTeam = viewer.getTeam();
            if (team != null) {
                Team.EnumVisible visible = team.getNameTagVisibility();
                if (visible == Team.EnumVisible.ALWAYS) {
                    return true;
                }
                if (visible == Team.EnumVisible.NEVER) {
                    return false;
                }
                if (visible == Team.EnumVisible.HIDE_FOR_OTHER_TEAMS) {
                    return viewerTeam == null || team.isSameTeam(viewerTeam);
                }
                if (visible == Team.EnumVisible.HIDE_FOR_OWN_TEAM) {
                    return viewerTeam == null || !team.isSameTeam(viewerTeam);
                }
                return true;
            }
        }
        return Minecraft.isGuiEnabled()
            && entity != viewer
            && !entity.isInvisibleToPlayer(viewer)
            && entity.riddenByEntity == null;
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
