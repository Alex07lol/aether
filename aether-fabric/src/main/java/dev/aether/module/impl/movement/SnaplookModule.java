package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Snaplook module - snaps the camera direction to the player's movement direction.
 * <p>
 * Ported from the Forge Aether PvP modules. Useful for PvP to quickly face opponents.
 */
public class SnaplookModule extends AbstractModule {

    public static final String ID = "snaplook";

    public SnaplookModule() {
        super(ModuleMetadata.builder(ID, "Snaplook")
            .category(ModuleCategory.PVP)
            .description("Snap camera to movement direction")
            .build());

        addKeybind("keybind", "Keybind", Keyboard.KEY_B);
    }
}
