package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Displays numerical ping with color thresholds in the multiplayer tab list. */
public final class TabListCustomizerModule extends AbstractModule {

    public static final String ID = "interface_tablist_customizer";

    public TabListCustomizerModule() {
        super(ModuleMetadata.builder(ID, "Tab List Customizer")
            .category(ModuleCategory.INTERFACE)
            .description("Show color-coded numerical ping in the player tab list")
            .build());
        addBool("numericalPing", "Numerical Ping", true);
    }
}
