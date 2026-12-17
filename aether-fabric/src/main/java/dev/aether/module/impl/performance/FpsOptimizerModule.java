package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * FPS Optimizer module - performance helpers that vanilla does not have.
 * <p>
 * Entity Culling skips non-player entities outside the view cone. Memory Cleanup asks Java to
 * collect memory when more than 70 percent of the heap is used, at most once every 45 seconds.
 * Graphics, VBO, smooth lighting and render distance stay in the vanilla video settings.
 */
public class FpsOptimizerModule extends AbstractModule {

    public static final String ID = "fps_optimizer";

    public FpsOptimizerModule() {
        super(ModuleMetadata.builder(ID, "FPS Optimizer")
            .category(ModuleCategory.PERFORMANCE)
            .description("Performance switches: entity culling and memory cleanup")
            .build());

        addBool("entityCulling", "Entity Culling", true)
            .description("Skip non-player entities outside the view cone");
        addBool("memoryCleanup", "Memory Cleanup", false)
            .description("Run a memory cleanup when more than 70 percent of the heap is used");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Z);
    }
}
