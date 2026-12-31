package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.module.ClientModule.ModuleCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.EntityArrow;
import net.minecraft.entity.projectile.EntityThrowable;
import net.minecraft.util.EnumParticleTypes;

public final class ProjectileTrailModule extends AbstractModule {
    private static ProjectileTrailModule instance;
    private long lastTick = Long.MIN_VALUE;
    private int remaining;

    public ProjectileTrailModule() {
        super(ModuleMetadata.builder("projectile_trail", "Projectile Trails")
                .category(ModuleCategory.GRAPHICS)
                .description("Leave a short particle trail on your own moving projectiles when the owner is known.").build());
        addChoice("style", "Trail", "Spark", "Spark", "Smoke", "Magic");
        addBool("arrows", "Arrows", true);
        addBool("throws", "Thrown Items", true);
        instance = this;
    }

    public static void sample(Entity e) {
        ProjectileTrailModule m = instance;
        if (m == null || !m.isEnabled() || e.isDead || !e.worldObj.isRemote || e.onGround) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != e.worldObj || mc.thePlayer == null || mc.gameSettings.hideGUI
                || mc.thePlayer.getDistanceSqToEntity(e) > 32 * 32) return;
        double dx = e.posX - e.prevPosX, dy = e.posY - e.prevPosY, dz = e.posZ - e.prevPosZ;
        if (dx * dx + dy * dy + dz * dz < 0.0025) return;
        if (e instanceof EntityArrow) {
            if (!m.boolValue("arrows", true) || ((EntityArrow)e).shootingEntity != mc.thePlayer) return;
        } else if (!(e instanceof EntityThrowable) || !m.boolValue("throws", true)
                || ((EntityThrowable)e).getThrower() != mc.thePlayer) return;
        long tick = e.worldObj.getTotalWorldTime();
        if (tick != m.lastTick) { m.remaining = 8; m.lastTick = tick; }
        if (m.remaining == 0) return;
        m.remaining--;
        String style = m.stringValue("style", "Spark");
        EnumParticleTypes type = "Smoke".equals(style) ? EnumParticleTypes.SMOKE_NORMAL
                : "Magic".equals(style) ? EnumParticleTypes.CRIT_MAGIC : EnumParticleTypes.FIREWORKS_SPARK;
        e.worldObj.spawnParticle(type, e.prevPosX, e.prevPosY, e.prevPosZ, 0, 0, 0);
    }
}
