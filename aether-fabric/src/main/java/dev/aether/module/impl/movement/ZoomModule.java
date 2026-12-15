package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Zoom module - increases the field of view for zoomed viewing.
 * <p>
 * Ported from the Forge Aether PvP modules. Provides a zoomed viewport effect.
 */
public class ZoomModule extends AbstractModule {

    public static final String ID = "zoom";

    public ZoomModule() {
        super(ModuleMetadata.builder(ID, "Zoom")
            .category(ModuleCategory.PVP)
            .description("Zoom in on the game world")
            .build());

        addNumber("zoomPercent", "Zoom Level", 30, 10, 80, 5)
            .description("Field of view while zoom is enabled, as a percentage");
        addKeybind("keybind", "Keybind", Keyboard.KEY_N);
    }
}
