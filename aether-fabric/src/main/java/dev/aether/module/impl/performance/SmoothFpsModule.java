package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Stabilizes frame pacing by flushing queued GPU commands at frame end. */
public final class SmoothFpsModule extends AbstractModule {

    public static final String ID = "smooth_fps";

    public SmoothFpsModule() {
        super(ModuleMetadata.builder(ID, "Smooth FPS")
            .category(ModuleCategory.PERFORMANCE)
            .description("Flushes OpenGL pipeline at frame end to stabilize frame pacing")
            .build());
    }
}
