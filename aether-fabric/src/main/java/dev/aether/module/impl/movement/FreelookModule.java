package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Freelook module - lets you look around without turning your player.
 * <p>
 * While the module is on, the camera moves to third person and follows the mouse, while the
 * player's body rotation stays frozen. Sensitivity scales the camera speed against vanilla's
 * mouse sensitivity; Invert X and Invert Y flip each axis. The camera state lives in
 * {@code FreelookState}; the hooks are in {@code MouseHelperMixin}, {@code EntityMixin} and
 * {@code EntityRendererMixin}.
 */
public class FreelookModule extends AbstractModule {

    public static final String ID = "freelook";

    public FreelookModule() {
        super(ModuleMetadata.builder(ID, "Freelook")
            .category(ModuleCategory.PVP)
            .description("Look around without turning your player")
            .build());

        addNumber("sensitivity", "Sensitivity %", 100, 10, 300, 10)
            .description("Camera speed as a percentage of vanilla mouse sensitivity");
        addBool("invertX", "Invert X", false)
            .description("Flip the horizontal camera direction");
        addBool("invertY", "Invert Y", false)
            .description("Flip the vertical camera direction");
        addKeybind("keybind", "Keybind", Keyboard.KEY_V);
    }
}
