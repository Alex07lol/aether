package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Freelook module - allows the player to look around independently of movement direction.
 * <p>
 * Ported from the Forge Aether PvP modules. Enables camera freelook while maintaining
 * player movement orientation.
 */
public class FreelookModule extends AbstractModule {

    public static final String ID = "freelook";

    public FreelookModule() {
        super(ModuleMetadata.builder(ID, "Freelook")
            .category(ModuleCategory.PVP)
            .description("Independent camera and movement direction")
            .build());

        addKeybind("keybind", "Keybind", Keyboard.KEY_V);
    }
}
