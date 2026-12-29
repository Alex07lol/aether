package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Modifies combat hit particles (Always Sharpness, Always Criticals, Show Criticals/Sharpness,
 * and particle burst multipliers).
 */
public final class ParticleModifierModule extends AbstractModule {

    public static final String ID = "particle_modifier";

    public ParticleModifierModule() {
        super(ModuleMetadata.builder(ID, "Particle Modifier")
            .category(ModuleCategory.GRAPHICS)
            .description("Always Sharpness, Always Criticals, and hit particle multipliers")
            .build());
        addBool("showCriticals", "Show Criticals", true);
        addBool("showSharpness", "Show Sharpness", true);
        addBool("alwaysSharpness", "Always Sharpness", false);
        addBool("alwaysCriticals", "Always Criticals", false);
        addNumber("critMultiplier", "Crit Multiplier", 1, 1, 10, 1);
        addNumber("sharpnessMultiplier", "Sharpness Multiplier", 1, 1, 10, 1);
    }
}
