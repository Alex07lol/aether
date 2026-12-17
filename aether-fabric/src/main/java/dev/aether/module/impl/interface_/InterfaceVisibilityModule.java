package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import org.lwjgl.input.Keyboard;

/** Hides one vanilla HUD element when enabled. */
public final class InterfaceVisibilityModule extends AbstractModule {
    public static final String SCOREBOARD_ID = "interface.scoreboard";
    public static final String BOSSBAR_ID = "interface.bossbar";

    private InterfaceVisibilityModule(String id, String name, String description) {
        super(ModuleMetadata.builder(id, name).category(ModuleCategory.INTERFACE)
            .description(description).build());
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }

    public static InterfaceVisibilityModule scoreboard() {
        return new InterfaceVisibilityModule(SCOREBOARD_ID, "Hide Scoreboard",
            "Hide the sidebar scoreboard while keeping its game data intact");
    }

    public static InterfaceVisibilityModule bossbar() {
        return new InterfaceVisibilityModule(BOSSBAR_ID, "Hide Boss Bar",
            "Hide the vanilla boss bar from the game HUD");
    }
}
