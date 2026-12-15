package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Sound Tweaks module - volume sliders for a few groups of sounds, on top of the vanilla
 * category volumes.
 * <p>
 * This port has three groups: your own step sounds, step sounds from elsewhere, and explosions
 * (including the fuse hiss before TNT or a creeper goes off). Each slider is a percentage of the
 * vanilla volume. 100 % leaves the sound as vanilla.
 */
public class SoundTweaksModule extends AbstractModule {

    public static final String ID = "sound_tweaks";

    public SoundTweaksModule() {
        super(ModuleMetadata.builder(ID, "Sound Tweaks")
            .category(ModuleCategory.GRAPHICS)
            .description("Volume sliders for steps and explosions")
            .build());
        addNumber("ownSteps", "Own Steps %", 100, 0, 200, 5)
            .description("Volume of your own step sounds, in percent");
        addNumber("otherSteps", "Other Steps %", 100, 0, 200, 5)
            .description("Volume of step sounds not at your position, in percent");
        addNumber("explosions", "Explosions %", 100, 0, 200, 5)
            .description("Volume of explosions and fuse hisses, in percent");
        addBool("allowLouder", "Allow Above 100%", false)
            .description("Let a boosted sound go past the vanilla loudest; off caps the result at 100 %");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
