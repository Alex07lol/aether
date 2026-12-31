package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.module.ClientModule.ModuleCategory;

public final class ServerProfilesModule extends AbstractModule {
    public static final String ID = "server_profiles";
    public ServerProfilesModule() {
        super(ModuleMetadata.builder(ID, "Server Profiles").category(ModuleCategory.INTERFACE)
                .description("Save HUD and graphics settings separately for each multiplayer address. Disconnect to restore global settings.").build());
    }
}
