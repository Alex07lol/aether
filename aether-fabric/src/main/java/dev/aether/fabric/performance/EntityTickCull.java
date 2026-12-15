package dev.aether.fabric.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.EntityTickCullModule;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

/**
 * Decides when an entity gets the cheap tick for {@link EntityTickCullModule}. Only client worlds
 * are touched, only living entities, and never players.
 */
public final class EntityTickCull {

    private EntityTickCull() {
    }

    public static boolean shouldSkip(World world, Entity entity) {
        if (world == null || !world.isRemote) {
            return false;
        }
        AbstractModule module = AbstractModule.getModule(EntityTickCullModule.ID);
        if (module == null || !module.isEnabled()) {
            return false;
        }
        if (!(entity instanceof EntityLivingBase) || entity instanceof EntityPlayer) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || entity == mc.thePlayer) {
            return false;
        }
        double range = module.intValue("distance", 48);
        double dx = entity.posX - mc.thePlayer.posX;
        double dy = entity.posY - mc.thePlayer.posY;
        double dz = entity.posZ - mc.thePlayer.posZ;
        return dx * dx + dy * dy + dz * dz > range * range;
    }

    /** Moves the previous-tick values up to date so the frozen mob draws without a jump. */
    public static void cheapTick(Entity entity) {
        entity.prevPosX = entity.posX;
        entity.prevPosY = entity.posY;
        entity.prevPosZ = entity.posZ;
        entity.prevRotationYaw = entity.rotationYaw;
        entity.prevRotationPitch = entity.rotationPitch;
        entity.prevDistanceWalkedModified = entity.distanceWalkedModified;
    }
}
