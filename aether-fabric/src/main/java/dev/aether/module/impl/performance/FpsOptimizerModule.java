package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * FPS Optimizer module - enables various FPS optimization techniques.
 * <p>
 * Enables Aether's entity culling from one performance switch.
 */
public class FpsOptimizerModule extends AbstractModule {

    public static final String ID = "fps_optimizer";

    public FpsOptimizerModule() {
        super(ModuleMetadata.builder(ID, "FPS Optimizer")
            .category(ModuleCategory.PERFORMANCE)
            .description("Skip rendering non-player entities behind the camera or far away")
            .build());

        addBool("entityCulling", "Entity Culling", true)
            .description("Skip non-player entities outside the view cone");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Z);
    }
}
