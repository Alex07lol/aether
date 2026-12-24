package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Optional confirmation guard before leaving a multiplayer server. */
public final class ConfirmDisconnectModule extends AbstractModule {

    public static final String ID = "qol_confirm_disconnect";

    public ConfirmDisconnectModule() {
        super(ModuleMetadata.builder(ID, "Confirm Disconnect")
            .category(ModuleCategory.INTERFACE)
            .description("Require a second click before disconnecting from multiplayer")
            .build());
    }
}
