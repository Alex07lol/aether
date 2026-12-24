package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Freelook module - lets you look around without turning your player.
 * <p>
 * Enable the module, then hold its key (default V) to look around in third person; releasing
 * the key returns to the previous camera view. The camera follows the mouse using vanilla's
 * sensitivity curve, scaled by the module's Sensitivity setting. Invert X and Invert Y flip each
 * axis. The camera state lives in {@code FreelookState}; the hooks are in
 * {@code MouseHelperMixin}, {@code EntityMixin}, {@code EntityRendererMixin} and
 * {@code RenderManagerMixin}.
 */
public class FreelookModule extends AbstractModule {

    public static final String ID = "freelook";

    public FreelookModule() {
        super(ModuleMetadata.builder(ID, "Freelook")
            .category(ModuleCategory.PVP)
            .description("Hold the key to look around without turning your player")
            .build());

        addNumber("sensitivity", "Sensitivity %", 100, 10, 300, 10)
            .description("Camera speed as a percentage of vanilla mouse sensitivity");
        addBool("invertX", "Invert X", false)
            .description("Flip the horizontal camera direction");
        addBool("invertY", "Invert Y", false)
            .description("Flip the vertical camera direction");
        addKeybind("keybind", "Hold Key", Keyboard.KEY_V);
    }
}
