package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Local-only display privacy module for hiding the player's own username on screen.
 * Never modifies outgoing packets, chat, or authentication state.
 */
public final class NickHiderModule extends AbstractModule {

    public static final String ID = "interface_nick_hider";

    public NickHiderModule() {
        super(ModuleMetadata.builder(ID, "Nick Hider")
            .category(ModuleCategory.INTERFACE)
            .description("Locally replace your own display name in HUD readouts")
            .build());
        addText("alias", "Display Alias", "AetherPlayer")
            .description("Local-only alias shown instead of your username");
    }

    public static String mask(String realName) {
        if (realName == null || realName.isEmpty()) return realName;
        AbstractModule mod = AbstractModule.getModule(ID);
        if (!(mod instanceof NickHiderModule) || !mod.isEnabled()) return realName;
        String alias = mod.stringValue("alias", "AetherPlayer");
        return (alias == null || alias.trim().isEmpty()) ? "AetherPlayer" : alias.trim();
    }
}
