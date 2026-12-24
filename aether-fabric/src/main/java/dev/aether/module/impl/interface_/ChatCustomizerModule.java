package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Adds optional timestamps and local player mention highlighting to incoming chat. */
public final class ChatCustomizerModule extends AbstractModule {

    public static final String ID = "interface_chat_customizer";

    public ChatCustomizerModule() {
        super(ModuleMetadata.builder(ID, "Chat Customizer")
            .category(ModuleCategory.INTERFACE)
            .description("Add timestamps and mention highlights to chat messages")
            .build());
        addBool("timestamps", "Show Timestamps", true);
        addBool("mentionHighlight", "Highlight Mentions", true);
    }
}
