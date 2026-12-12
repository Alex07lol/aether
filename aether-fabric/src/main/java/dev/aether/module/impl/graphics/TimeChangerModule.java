package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Time Changer module - changes the time of day.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Changes the game time.
 */
public class TimeChangerModule extends AbstractModule {

    public static final String ID = "time_changer";

    public TimeChangerModule() {
        super(ModuleMetadata.builder(ID, "Time Changer")
            .category(ModuleCategory.GRAPHICS)
            .description("Change time of day")
            .build());

        addNumber("time", "Time of Day", 0, 0, 24000, 1000)
            .description("Game time (0-24000, 0=night, 6000=day, 12000=night)");
        addKeybind("keybind", "Keybind", Keyboard.KEY_M);
    }
}