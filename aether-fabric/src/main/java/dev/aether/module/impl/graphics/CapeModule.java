package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Local cape choice used by the vanilla cape layer for the current player. */
public final class CapeModule extends AbstractModule {
    public static final String ID = "cosmetics.cape";

    public CapeModule() {
        super(ModuleMetadata.builder(ID, "Cape")
            .category(ModuleCategory.COSMETICS)
            .description("Wear a built-in or imported cape")
            .build());
        addBool("autoShare", "Auto-share equipped cape", true)
            .description("Publish your equipped cape to other Aether players, including imported images");
        addText("selected", "Selected Cape", "midnight");
    }
}
