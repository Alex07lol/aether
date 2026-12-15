package dev.aether.fabric.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.ParticleCullModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;

/** Decides when a particle skips block collision for {@link ParticleCullModule}. */
public final class ParticleCull {

    private ParticleCull() {
    }

    public static boolean shouldSkip(World world, Entity entity) {
        if (!(entity instanceof EntityFX)) {
            return false;
        }
        if (world == null || !world.isRemote) {
            return false;
        }
        AbstractModule module = AbstractModule.getModule(ParticleCullModule.ID);
        if (module == null || !module.isEnabled()) {
            return false;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return false;
        }
        double range = module.intValue("distance", 24);
        double dx = entity.posX - mc.thePlayer.posX;
        double dy = entity.posY - mc.thePlayer.posY;
        double dz = entity.posZ - mc.thePlayer.posZ;
        return dx * dx + dy * dy + dz * dz > range * range;
    }
}
