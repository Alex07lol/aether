package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Configurable screen vignette/tint triggered by locally observed player damage. */
public final class DamageOverlayModule extends AbstractModule {

    public static final String ID = "graphics_damage_overlay";

    public DamageOverlayModule() {
        super(ModuleMetadata.builder(ID, "Damage Overlay")
            .category(ModuleCategory.GRAPHICS)
            .description("Configurable screen edge vignette when taking damage")
            .build());
        addColor("color", "Overlay Color", 0xFFEF4444);
        addNumber("opacity", "Max Opacity (%)", 35, 5, 80, 5);
        addNumber("durationMs", "Fade Duration (ms)", 350, 100, 1000, 50);
    }
}
