package dev.aether.fabric.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.EntityTickCullModule;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLiving;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.boss.IBossDisplayData;
import net.minecraft.entity.monster.EntityBlaze;
import net.minecraft.entity.monster.EntityCreeper;
import net.minecraft.entity.monster.EntityEnderman;
import net.minecraft.entity.monster.EntityEndermite;
import net.minecraft.entity.monster.EntityGuardian;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.Set;

/**
 * Decides when an entity gets the cheap tick for {@link EntityTickCullModule}. Only client worlds
 * are touched, only living entities, and never players. A mob is skipped only after it has been
 * seen drawn through the normal renderer, has not been drawn for at least two render passes,
 * is beyond the distance from both camera and player, and passes every safety exclusion.
 */
public final class EntityTickCull {

    private static final Set<Class<?>> DRAWN_CLASSES = new HashSet<Class<?>>();
    private static int pass;

    private EntityTickCull() {
    }

    /** Called at the start of every RenderGlobal.renderEntities pass. */
    public static void beginPass() {
        pass++;
    }

    /** Called by RenderManagerMixin when a living entity reaches the normal renderer. */
    public static void markDrawn(Entity entity) {
        if (entity instanceof EntityLivingBase && entity instanceof TickCullAccess) {
            ((TickCullAccess) entity).aether$setDrawnPass(pass);
            DRAWN_CLASSES.add(entity.getClass());
        }
    }

    public static boolean shouldSkip(World world, Entity entity) {
        if (world == null || !world.isRemote) {
            return false;
        }
        AbstractModule module = AbstractModule.getModule(EntityTickCullModule.ID);
        if (module == null || !module.isEnabled()) {
            return false;
        }
        if (!(entity instanceof EntityLivingBase) || entity instanceof EntityPlayer
            || !(entity instanceof TickCullAccess)) {
            return false;
        }
        EntityLivingBase living = (EntityLivingBase) entity;
        TickCullAccess access = (TickCullAccess) entity;
        if (pass - access.aether$drawnPass() <= 1) {
            return false;
        }
        if (!DRAWN_CLASSES.contains(entity.getClass())) {
            return false;
        }
        if (!eligible(living)) {
            return false;
        }
        if (((TickCullAccess) entity).aether$hasRecentHit()) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        Entity camera = mc == null ? null : mc.getRenderViewEntity();
        EntityPlayer player = mc == null ? null : mc.thePlayer;
        if (camera == null || player == null || entity == camera || entity == player) {
            return false;
        }
        double range = Math.max(0, module.intValue("distance", 6));
        if (range <= 0.0D) {
            return false;
        }
        double limit = range * range;
        if (squared(entity, camera) <= limit || squared(entity, player) <= limit) {
            return false;
        }
        if (entity == mc.pointedEntity
            || (mc.objectMouseOver != null && mc.objectMouseOver.entityHit == entity)) {
            return false;
        }
        if (player.getLastAttacker() == entity || living.getLastAttacker() == player) {
            return false;
        }
        if (player.fishEntity != null && player.fishEntity.caughtEntity == entity) {
            return false;
        }
        return living.getDataWatcher() == null
            || living.getDataWatcher().getWatchableObjectInt(7) == 0;
    }

    private static boolean eligible(EntityLivingBase entity) {
        if (entity.ridingEntity != null || entity.riddenByEntity != null) {
            return false;
        }
        if (entity.hurtTime > 0 || entity.deathTime > 0 || entity.isSwingInProgress
            || entity.getHealth() <= 0.0F) {
            return false;
        }
        if (entity instanceof IBossDisplayData || entity instanceof EntityCreeper
            || entity instanceof EntityBlaze || entity instanceof EntityEnderman
            || entity instanceof EntityEndermite || entity instanceof EntityGuardian) {
            return false;
        }
        if (entity instanceof EntityLiving && ((EntityLiving) entity).getLeashed()) {
            return false;
        }
        return true;
    }

    /** Runs the safe cheap tick for a skipped entity. */
    public static void cheapTick(Entity entity) {
        if (entity instanceof TickCullAccess) {
            ((TickCullAccess) entity).aether$cheapTick();
        }
    }

    private static double squared(Entity a, Entity b) {
        double dx = a.posX - b.posX;
        double dy = a.posY - b.posY;
        double dz = a.posZ - b.posZ;
        return dx * dx + dy * dy + dz * dz;
    }
}
