package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Entity Tick Cull module - skips the full client tick of far, off-screen living entities.
 * <p>
 * A mob is skipped only after it has been seen through the normal renderer, has not been drawn
 * in the last two render passes, is farther than the set distance from both camera and player,
 * and is not a player, boss, rider, ridden or leashed mob, hurt/dying/swinging mob, creeper,
 * blaze, enderman, endermite or guardian, potion-effect mob, pointed-at mob, last attacker or
 * fishing target. Skipped mobs get a cheap tick that keeps server position interpolation and
 * walking/body-yaw animation alive. Written for Aether from the behaviour of luka's hcfopt
 * TickCull (GPL-3.0, read only).
 */
public class EntityTickCullModule extends AbstractModule {

    public static final String ID = "entity_tick_cull";

    public EntityTickCullModule() {
        super(ModuleMetadata.builder(ID, "Entity Tick Cull")
            .category(ModuleCategory.PERFORMANCE)
            .description("Skips the full tick of far off-screen mobs safely")
            .build());
        addNumber("distance", "Skip Beyond Distance", 6, 2, 128, 1)
            .description("Off-screen mobs farther than this many blocks from you get the cheap tick");
    }
}
