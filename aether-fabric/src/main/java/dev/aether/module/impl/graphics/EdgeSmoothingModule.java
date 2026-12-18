package dev.aether.module.impl.graphics;

import dev.aether.fabric.graphics.EdgeSmoothingRenderer;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Optional OpenGL screen-space edge smoothing before the HUD is drawn. */
public final class EdgeSmoothingModule extends AbstractModule {
    public static final String ID = "edge_smoothing";

    public EdgeSmoothingModule() {
        super(ModuleMetadata.builder(ID, "Edge Smoothing")
            .category(ModuleCategory.GRAPHICS)
            .description("OpenGL screen-space antialiasing for world edges")
            .build());
    }

    @Override
    protected void onEnable() {
        EdgeSmoothingRenderer.retry();
    }

    @Override
    protected void onDisable() {
        EdgeSmoothingRenderer.release();
    }
}
