package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Particle Cull module - far particles move without block collision.
 * <p>
 * A particle farther than the set distance from the player skips the block collision check in
 * {@code Entity.moveEntity}. Close particles, and all particles when the module is off, keep the
 * vanilla collision. Written for Aether from the behaviour of luka's hcfopt particle collision
 * work (GPL-3.0, read only).
 */
public class ParticleCullModule extends AbstractModule {

    public static final String ID = "particle_cull";

    public ParticleCullModule() {
        super(ModuleMetadata.builder(ID, "Particle Cull")
            .category(ModuleCategory.PERFORMANCE)
            .description("Far particles skip block collision checks")
            .build());
        addNumber("distance", "Skip Beyond Distance", 24, 8, 64, 1)
            .description("Particles farther than this many blocks from you skip collision");
    }
}
