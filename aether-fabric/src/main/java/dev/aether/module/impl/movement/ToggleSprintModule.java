package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Toggle sprint module - allows the player to hold sprint without continuously pressing the sprint key.
 * <p>
 * Ported from the Forge Aether PvP modules. When enabled, the player will automatically
 * sprint when moving forward, and can toggle sprint on/off with the configured keybind.
 */
public class ToggleSprintModule extends AbstractModule {

    public static final String ID = "toggle_sprint";

    public ToggleSprintModule() {
        super(ModuleMetadata.builder(ID, "Toggle Sprint")
            .category(ModuleCategory.PVP)
            .description("Automatically sprint when moving forward")
            .build());

        addKeybind("keybind", "Keybind", Keyboard.KEY_X);
    }
}
