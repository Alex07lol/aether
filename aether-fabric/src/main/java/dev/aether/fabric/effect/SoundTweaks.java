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
 * "random.fuse" is an explosion or fuse. The remaining groups are matched by their vanilla
 * sound name prefixes. Every other sound stays at vanilla volume.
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
        } else if (path.startsWith("game.player.") || path.contains("attack.player")) {
            percent = module.intValue("players", 100);
        } else if (path.equals("random.burp") || path.equals("random.eat") || path.equals("random.drink")) {
            percent = module.intValue("players", 100);
        } else if (path.startsWith("mob.")) {
            percent = module.intValue("mobs", 100);
        } else if (path.startsWith("ambient.weather.")) {
            percent = module.intValue("weather", 100);
        } else if (path.startsWith("music.")) {
            percent = module.intValue("music", 100);
        } else if (path.startsWith("records.") || path.startsWith("music_disc.")) {
            percent = module.intValue("records", 100);
        } else if (path.startsWith("portal.")) {
            percent = module.intValue("portals", 100);
        } else if (path.startsWith("gui.") || path.equals("random.click")) {
            percent = module.intValue("ui", 100);
        } else if (path.startsWith("note.") || path.startsWith("block.note_block.")) {
            percent = module.intValue("notes", 100);
        } else if (path.startsWith("random.bow")) {
            percent = module.intValue("bow", 100);
        } else if (path.startsWith("fireworks.")) {
            percent = module.intValue("fireworks", 100);
        } else if (path.startsWith("fire.") || path.equals("random.fizz")) {
            percent = module.intValue("fire", 100);
        } else if (path.startsWith("liquid.") || path.equals("random.splash")
            || path.equals("random.swim")) {
            percent = module.intValue("liquids", 100);
        } else if (path.startsWith("random.anvil")) {
            percent = module.intValue("anvils", 100);
        } else if (path.startsWith("random.chest") || path.startsWith("random.door")
            || path.startsWith("random.trapdoor") || path.startsWith("random.enderchest")) {
            percent = module.intValue("containers", 100);
        } else if (path.startsWith("random.orb") || path.equals("random.levelup")) {
            percent = module.intValue("xp", 100);
        } else if (path.equals("random.pop") || path.contains("item.pickup")) {
            percent = module.intValue("pickups", 100);
        } else if (path.startsWith("minecart.")) {
            percent = module.intValue("minecarts", 100);
        } else if (path.startsWith("dig.") || path.startsWith("random.break")) {
            percent = module.intValue("blocks", 100);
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
