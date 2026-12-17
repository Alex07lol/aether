package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Toggle sprint module - allows the player to hold sprint without continuously pressing the sprint key.
 * <p>
 * Ported from the Forge Aether PvP modules. When enabled, the player will automatically
 * sprint when moving forward. The status text appears on the HUD while sprinting and can be
 * turned off or recoloured.
 */
public class ToggleSprintModule extends AbstractModule {

    public static final String ID = "toggle_sprint";

    public ToggleSprintModule() {
        super(ModuleMetadata.builder(ID, "Toggle Sprint")
            .category(ModuleCategory.PVP)
            .description("Automatically sprint when moving forward")
            .build());

        addBool("showStatus", "Show Status", true)
            .description("Show the sprint status text on the HUD");
        addBool("showBackground", "Show Background", true)
            .description("Draw a background box behind the status text");
        addColor("textColor", "Text Color", 0xFFFFFFFF)
            .description("Colour of the status text");
        addColor("backgroundColor", "Background Color", 0x6F000000)
            .description("Colour of the status background box");
        addKeybind("keybind", "Keybind", Keyboard.KEY_X);
    }
}
