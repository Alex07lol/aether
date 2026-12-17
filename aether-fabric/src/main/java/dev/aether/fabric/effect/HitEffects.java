package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.HitEffectsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.util.EnumParticleTypes;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Random;

/**
 * Client-side hit particles for {@link HitEffectsModule}. Called from
 * {@code PlayerControllerMPMixin.attackEntity} for the hit burst, and from
 * {@code AetherModuleEffects.tick} to watch the entities you hit and play the kill effect when
 * one dies.
 */
public final class HitEffects {

    private static final Random RANDOM = new Random();
    private static final Map<Integer, EntityLivingBase> TRACKED =
        new HashMap<Integer, EntityLivingBase>();

    private HitEffects() {
    }

    /** Called when the player attacks an entity. */
    public static void onAttack(Entity target) {
        AbstractModule module = AbstractModule.getModule(HitEffectsModule.ID);
        if (module == null || !module.isEnabled() || !(target instanceof EntityLivingBase)) {
            return;
        }
        EntityLivingBase living = (EntityLivingBase) target;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null) {
            return;
        }
        double x = living.posX;
        double y = living.posY + living.height * 0.5D;
        double z = living.posZ;
        if (module.boolValue("sparks", true)) {
            spawnDust(mc, x, y, z, module.intValue("sparkColor", 0xFFFFAA00),
                module.intValue("sparkCount", 6));
        }
        if (module.boolValue("blood", true)) {
            spawnDust(mc, x, living.posY + living.height * 0.75D, z,
                module.intValue("bloodColor", 0xFFAA0000), module.intValue("bloodCount", 8));
        }
        if (module.boolValue("sound", false) && mc.thePlayer != null) {
            mc.thePlayer.playSound("dig.stone", 0.5F, 1.2F);
        }
        if (module.boolValue("killEffect", true)) {
            TRACKED.put(Integer.valueOf(living.getEntityId()), living);
        }
    }

    /** Watches tracked targets and plays the kill effect when one dies. */
    public static void tick(Minecraft mc) {
        AbstractModule module = AbstractModule.getModule(HitEffectsModule.ID);
        if (module == null || !module.isEnabled() || mc == null || mc.theWorld == null) {
            TRACKED.clear();
            return;
        }
        Iterator<Map.Entry<Integer, EntityLivingBase>> iterator = TRACKED.entrySet().iterator();
        while (iterator.hasNext()) {
            EntityLivingBase entity = iterator.next().getValue();
            if (entity == null || entity.worldObj != mc.theWorld) {
                iterator.remove();
                continue;
            }
            if (entity.isDead || entity.getHealth() <= 0.0F) {
                spawnKill(mc, module, entity);
                iterator.remove();
            }
        }
    }

    private static void spawnDust(Minecraft mc, double x, double y, double z, int color, int count) {
        float red = (color >> 16 & 255) / 255.0F;
        float green = (color >> 8 & 255) / 255.0F;
        float blue = (color & 255) / 255.0F;
        for (int i = 0; i < count; i++) {
            double dx = (RANDOM.nextDouble() - 0.5D) * 0.8D;
            double dy = (RANDOM.nextDouble() - 0.5D) * 0.8D;
            double dz = (RANDOM.nextDouble() - 0.5D) * 0.8D;
            mc.theWorld.spawnParticle(EnumParticleTypes.REDSTONE, x + dx, y + dy, z + dz,
                red, green, blue);
        }
    }

    private static void spawnKill(Minecraft mc, AbstractModule module, EntityLivingBase entity) {
        String style = module.stringValue("killStyle", "Firework");
        if ("None".equalsIgnoreCase(style)) {
            return;
        }
        int count = module.intValue("killCount", 20);
        double x = entity.posX;
        double y = entity.posY + entity.height * 0.5D;
        double z = entity.posZ;
        EnumParticleTypes type;
        if ("Flame".equalsIgnoreCase(style)) {
            type = EnumParticleTypes.FLAME;
        } else if ("Explosion".equalsIgnoreCase(style)) {
            type = EnumParticleTypes.EXPLOSION_NORMAL;
        } else if ("Crit".equalsIgnoreCase(style)) {
            type = EnumParticleTypes.CRIT_MAGIC;
        } else {
            type = EnumParticleTypes.FIREWORKS_SPARK;
        }
        for (int i = 0; i < count; i++) {
            double vx = (RANDOM.nextDouble() - 0.5D) * 0.6D;
            double vy = RANDOM.nextDouble() * 0.5D;
            double vz = (RANDOM.nextDouble() - 0.5D) * 0.6D;
            mc.theWorld.spawnParticle(type, x, y, z, vx, vy, vz);
        }
    }
}
