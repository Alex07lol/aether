package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.SoundTweaksModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ResourceLocation;

import java.util.Locale;

/**
 * Volume factor for {@link SoundTweaksModule}, used by SoundManagerMixin.
 * <p>
 * The sound name decides the group: "step" in the path is a step (own when its position is
 * within 1.5 blocks of the player, otherwise other); "explode", "explosion", "tnt" or
 * "random.fuse" is an explosion or fuse. Every other sound stays at vanilla volume.
 */
public final class SoundTweaks {

    /** Sounds within this many blocks of the player count as your own steps. */
    private static final double OWN_STEP_RANGE_SQUARED = 1.5 * 1.5;
    private static final float CEILING = 4.0F;

    private SoundTweaks() {
    }

    /** The volume a sound plays at, from vanilla's own volume. */
    public static float adjust(float vanilla, ISound sound) {
        AbstractModule module = AbstractModule.getModule(SoundTweaksModule.ID);
        if (module == null || !module.isEnabled() || sound == null) {
            return vanilla;
        }
        ResourceLocation location = sound.getSoundLocation();
        if (location == null) {
            return vanilla;
        }
        String path = location.getResourcePath().toLowerCase(Locale.ROOT);
        float percent = 100.0F;
        if (path.contains("explode") || path.contains("explosion") || path.contains("tnt")
            || path.equals("random.fuse")) {
            percent = module.intValue("explosions", 100);
        } else if (path.contains("step")) {
            percent = isOwnStep(sound) ? module.intValue("ownSteps", 100)
                : module.intValue("otherSteps", 100);
        } else {
            return vanilla;
        }
        if (percent == 100.0F) {
            return vanilla;
        }
        float result = vanilla * percent / 100.0F;
        float ceiling = module.boolValue("allowLouder", false) ? CEILING : 1.0F;
        return Math.max(0.0F, Math.min(ceiling, result));
    }

    private static boolean isOwnStep(ISound sound) {
        Minecraft mc = Minecraft.getMinecraft();
        EntityPlayer player = mc == null ? null : mc.thePlayer;
        if (player == null) {
            return false;
        }
        double dx = sound.getXPosF() - player.posX;
        double dy = sound.getYPosF() - player.posY;
        double dz = sound.getZPosF() - player.posZ;
        return dx * dx + dy * dy + dz * dz <= OWN_STEP_RANGE_SQUARED;
    }
}
