package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * FPS Optimizer module - entity culling switch shared with the Entity Culling module.
 * <p>
 * Entity Culling skips non-player entities outside the view cone. Graphics, VBO, smooth
 * lighting and render distance stay in the vanilla video settings. There is no automatic
 * garbage collection: it stops the game while the heap is collected.
 */
public class FpsOptimizerModule extends AbstractModule {

    public static final String ID = "fps_optimizer";

    public FpsOptimizerModule() {
        super(ModuleMetadata.builder(ID, "FPS Optimizer")
            .category(ModuleCategory.PERFORMANCE)
            .description("Entity culling switch for the FPS Optimizer group")
            .build());

        addBool("entityCulling", "Entity Culling", true)
            .description("Skip non-player entities outside the view cone");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Z);
    }
}
