package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Hit Effects module - client-side particles when you hit or kill an entity.
 * <p>
 * Sparks and blood are coloured dust particles spawned at the hit point. The kill effect plays
 * when an entity you hit dies. All particles are spawned on the client only; nothing is sent to
 * the server. Hooks live in {@code PlayerControllerMPMixin} and {@code AetherModuleEffects}.
 */
public class HitEffectsModule extends AbstractModule {

    public static final String ID = "hit_effects";

    public HitEffectsModule() {
        super(ModuleMetadata.builder(ID, "Hit Effects")
            .category(ModuleCategory.GRAPHICS)
            .description("Sparks, blood and kill particles on hit")
            .build());
        addBool("sparks", "Sparks", true)
            .description("Spawn spark particles when you hit an entity");
        addColor("sparkColor", "Spark Color", 0xFFFFAA00)
            .description("Colour of the spark particles");
        addNumber("sparkCount", "Spark Count", 6, 1, 20, 1)
            .description("Number of spark particles per hit");
        addBool("blood", "Blood", true)
            .description("Spawn blood particles when you hit an entity");
        addColor("bloodColor", "Blood Color", 0xFFAA0000)
            .description("Colour of the blood particles");
        addNumber("bloodCount", "Blood Count", 8, 1, 20, 1)
            .description("Number of blood particles per hit");
        addBool("killEffect", "Kill Effect", true)
            .description("Play a particle burst when an entity you hit dies");
        addChoice("killStyle", "Kill Style", "Firework", "Firework", "Flame", "Explosion", "Crit", "None")
            .description("Particle style for the kill effect");
        addNumber("killCount", "Kill Count", 20, 5, 60, 1)
            .description("Number of particles in the kill effect");
        addBool("sound", "Hit Sound", false)
            .description("Play a short hit sound on attack");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
