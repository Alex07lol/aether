package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Renders full green grass sides on grass blocks adjacent to lower grass blocks. */
public final class BetterGrassModule extends AbstractModule {

    public static final String ID = "better_grass";

    public BetterGrassModule() {
        super(ModuleMetadata.builder(ID, "Better Grass")
            .category(ModuleCategory.GRAPHICS)
            .description("Extends top grass texture onto grass block sides")
            .build());
        addChoice("mode", "Mode", "Fast", "Off", "Fast", "Fancy");
    }
}
