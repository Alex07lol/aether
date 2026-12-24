package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Particle Cull module - far particles can optionally skip collision and can be culled by distance.
 * <p>
 * Both distance options are off by default (0), so particles keep exact vanilla collision and
 * rendering behavior unless the user chooses otherwise. Setting Skip Beyond Distance above 0
 * is an unsafe optimization: particles farther than that distance skip block collision and can
 * pass through blocks or ignore fire. Setting Cull Particles Beyond above 0 stops far particles
 * from spawning and removes existing ones on the next effect update. Written for Aether from the
 * behaviour of luka's hcfopt particle collision work (GPL-3.0, read only).
 */
public class ParticleCullModule extends AbstractModule {

    public static final String ID = "particle_cull";

    public ParticleCullModule() {
        super(ModuleMetadata.builder(ID, "Particle Cull")
            .category(ModuleCategory.PERFORMANCE)
            .description("Far particles skip block collision and can be culled by distance")
            .build());
        addNumber("distance", "Skip Collision Beyond (unsafe)", 0, 0, 64, 1)
            .description("Unsafe: particles farther than this many blocks skip block collision; 0 is off");
        addNumber("renderDistance", "Cull Particles Beyond", 0, 0, 64, 4)
            .description("Do not spawn or keep particles farther than this many blocks; 0 is off (vanilla)");
    }
}
