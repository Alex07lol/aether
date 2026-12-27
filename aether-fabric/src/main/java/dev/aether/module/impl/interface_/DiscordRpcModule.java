package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Controls Discord Rich Presence (IPC) integration for Aether Client. */
public final class DiscordRpcModule extends AbstractModule {

    public static final String ID = "discord_rpc";
    public static final String DEFAULT_APP_ID = "1586754067894636637";

    public DiscordRpcModule() {
        super(ModuleMetadata.builder(ID, "Discord RPC")
            .category(ModuleCategory.INTERFACE)
            .description("Shows Aether Client activity in Discord Rich Presence")
            .build());
        addText("clientId", "Discord App ID", System.getProperty("aether.discord.clientId", DEFAULT_APP_ID));
        addBool("showServer", "Show Server IP", true);
        addBool("showDetails", "Show Game State", true);
        addBool("showTimer", "Show Elapsed Time", true);
    }
}
