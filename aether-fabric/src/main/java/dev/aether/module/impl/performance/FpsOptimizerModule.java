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
        addBool("unfocusedFpsCap", "Cap Unfocused FPS", false)
            .description("Limit framerate when the Minecraft window is in the background");
        addNumber("unfocusedFps", "Unfocused FPS Limit", 30, 10, 60, 5)
            .description("Framerate cap while the window is unfocused");
        addBool("perfDiagnostics", "Perf Diagnostics Overlay", false)
            .description("Opt-in frame-time, chunk-budget, sprite, and GC diagnostic line");
        addKeybind("keybind", "Keybind", Keyboard.KEY_Z);
    }
}
