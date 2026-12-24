package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Controls individual 1.8.9 particle families at EffectRenderer.addEffect. */
public final class ParticleDetailsModule extends AbstractModule {
    public static final String ID = "particle_details";

    public ParticleDetailsModule() {
        super(ModuleMetadata.builder(ID, "Particle Details")
            .category(ModuleCategory.GRAPHICS)
            .description("Choose which particle effects the game creates")
            .build());
        addBool("smoke", "Smoke", true);
        addBool("flame", "Flame", true);
        addBool("portal", "Portal", true);
        addBool("redstone", "Redstone", true);
        addBool("explosions", "Explosions", true);
        addBool("fireworks", "Fireworks", true);
        addBool("rain", "Rain Splashes", true);
        addBool("critical", "Critical Hits", true);
        addNumber("maxParticles", "Max Particles (0 = vanilla)", 0, 0, 4000, 100)
            .description("Cap active particles across all layers to prevent particle-storm drops; 0 is off");
    }
}
