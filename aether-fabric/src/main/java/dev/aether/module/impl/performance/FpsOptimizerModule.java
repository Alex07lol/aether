package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * FPS Optimizer module - puts several performance options behind one switch.
 * <p>
 * Entity Culling skips non-player entities outside the view cone. Fast Graphics, Use VBO and
 * Fast Smooth Lighting apply the game's own video settings while the module is on and restore
 * them on the way out. Memory Cleanup asks Java to collect memory when more than 70 percent of
 * the heap is used, at most once every 45 seconds.
 */
public class FpsOptimizerModule extends AbstractModule {

    public static final String ID = "fps_optimizer";

    public FpsOptimizerModule() {
        super(ModuleMetadata.builder(ID, "FPS Optimizer")
            .category(ModuleCategory.PERFORMANCE)
            .description("Performance switches: entity culling, video settings and memory cleanup")
            .build());

        addBool("entityCulling", "Entity Culling", true)
            .description("Skip non-player entities outside the view cone");
        addBool("fastGraphics", "Fast Graphics", false)
            .description("Turn off fancy graphics while this module is on");
        addBool("useVbo", "Use VBO", false)
            .description("Turn on vertex buffer objects while this module is on");
        addBool("fastLighting", "Fast Smooth Lighting", false)
            .description("Turn off smooth lighting while this module is on");
        addBool("memoryCleanup", "Memory Cleanup", false)
            .description("Run a memory cleanup when more than 70 percent of the heap is used");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Z);
    }
}
