package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Entity Tick Cull module - skips the full client tick of far living entities.
 * <p>
 * A mob farther than the set distance from the player gets a cheap tick instead: its previous
 * position and rotation are moved into line with the current ones, so drawing stays smooth, and
 * its game logic is not run. Players are never skipped. Written for Aether from the behaviour of
 * luka's hcfopt TickCull (GPL-3.0, read only).
 */
public class EntityTickCullModule extends AbstractModule {

    public static final String ID = "entity_tick_cull";

    public EntityTickCullModule() {
        super(ModuleMetadata.builder(ID, "Entity Tick Cull")
            .category(ModuleCategory.PERFORMANCE)
            .description("Skips the full tick of far mobs")
            .build());
        addNumber("distance", "Skip Beyond Distance", 48, 16, 128, 1)
            .description("Mobs farther than this many blocks from you get the cheap tick");
    }
}
