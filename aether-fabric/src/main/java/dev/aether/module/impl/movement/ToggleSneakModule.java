package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Toggle sneak module - allows the player to hold sneak without continuously pressing the sneak key.
 * <p>
 * Ported from the Forge Aether PvP modules. When enabled, the player will automatically
 * sneak when the sneak key is held or toggled, depending on configuration.
 */
public class ToggleSneakModule extends AbstractModule {

    public static final String ID = "toggle_sneak";

    public ToggleSneakModule() {
        super(ModuleMetadata.builder(ID, "Toggle Sneak")
            .category(ModuleCategory.PVP)
            .description("Automatically sneak when needed")
            .build());

        addKeybind("keybind", "Keybind", Keyboard.KEY_C);
    }
}
