package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Time Changer module - changes the time of day visually.
 * <p>
 * Ported from the Forge Aether GraphicsModules and changed to a visual-only sky offset. The
 * client's real world time, moon phase, Day Counter and server time packets are not modified.
 */
public class TimeChangerModule extends AbstractModule {

    public static final String ID = "time_changer";

    public TimeChangerModule() {
        super(ModuleMetadata.builder(ID, "Time Changer")
            .category(ModuleCategory.GRAPHICS)
            .description("Shift the visual sky by an offset without changing real world time")
            .build());

        addNumber("time", "Time Offset", 0, 0, 24000, 1000)
            .description("Added to real world time (not a fixed clock time). "
                + "0 keeps the real sky; 12000 swaps noon and midnight.");
        addNumber("speed", "Visual Speed %", 100, 0, 1000, 10)
            .description("How fast the visual sky moves; 100 is normal speed and 0 freezes it");
        addKeybind("keybind", "Keybind", Keyboard.KEY_M);
    }
}
