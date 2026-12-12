package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * FPS Optimizer module - enables various FPS optimization techniques.
 * <p>
 * Ported from the Forge Aether PerformanceModules. Includes fast math, entity culling,
 * and other performance-enhancing features.
 */
public class FpsOptimizerModule extends AbstractModule {

    public static final String ID = "fps_optimizer";

    public FpsOptimizerModule() {
        super(ModuleMetadata.builder(ID, "FPS Optimizer")
            .category(ModuleCategory.PERFORMANCE)
            .description("Various FPS optimization techniques")
            .build());

        addBool("fastMath", "Fast Math", true)
            .description("Enables fast math optimizations for CPU-bound scenarios");
        addBool("entityCulling", "Entity Culling", true)
            .description("Skips rendering entities outside view frustum");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Z);
    }
}
