package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Toggle sneak module - allows the player to hold sneak without continuously pressing the sneak key.
 * <p>
 * Ported from the Forge Aether PvP modules. When enabled, the player will automatically sneak.
 * The status text appears on the HUD while sneaking and can be turned off or recoloured.
 */
public class ToggleSneakModule extends AbstractModule {

    public static final String ID = "toggle_sneak";

    public ToggleSneakModule() {
        super(ModuleMetadata.builder(ID, "Toggle Sneak")
            .category(ModuleCategory.PVP)
            .description("Automatically sneak when needed")
            .build());

        addBool("showStatus", "Show Status", true)
            .description("Show the sneak status text on the HUD");
        addBool("showBackground", "Show Background", true)
            .description("Draw a background box behind the status text");
        addColor("textColor", "Text Color", 0xFFFFFFFF)
            .description("Colour of the status text");
        addColor("backgroundColor", "Background Color", 0x6F000000)
            .description("Colour of the status background box");
        addKeybind("keybind", "Keybind", Keyboard.KEY_C);
    }
}
