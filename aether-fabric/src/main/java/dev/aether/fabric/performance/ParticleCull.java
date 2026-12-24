package dev.aether.fabric.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.ParticleCullModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.EntityFX;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;

/** Decides when a particle skips collision or is culled by distance for {@link ParticleCullModule}. */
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
        double range = module.intValue("distance", 0);
        if (range <= 0.0D) {
            return false;
        }
        return isBeyond(entity, range);
    }

    /** True when distance particle culling is on and has a non-zero radius. */
    public static boolean isRenderCullEnabled() {
        AbstractModule module = AbstractModule.getModule(ParticleCullModule.ID);
        return module != null && module.isEnabled() && module.intValue("renderDistance", 0) > 0;
    }

    /** True when this particle is farther than the module's draw distance. */
    public static boolean shouldCullRender(Entity entity) {
        if (!(entity instanceof EntityFX)) {
            return false;
        }
        AbstractModule module = AbstractModule.getModule(ParticleCullModule.ID);
        if (module == null || !module.isEnabled()) {
            return false;
        }
        double range = module.intValue("renderDistance", 0);
        if (range <= 0.0D) {
            return false;
        }
        return isBeyond(entity, range);
    }

    private static boolean isBeyond(Entity entity, double range) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return false;
        }
        Entity view = mc.getRenderViewEntity();
        if (view == null) {
            view = mc.thePlayer;
        }
        if (view == null) {
            return false;
        }
        double dx = entity.posX - view.posX;
        double dy = entity.posY - view.posY;
        double dz = entity.posZ - view.posZ;
        return dx * dx + dy * dy + dz * dz > range * range;
    }
}
