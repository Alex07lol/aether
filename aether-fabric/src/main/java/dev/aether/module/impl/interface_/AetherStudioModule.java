package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Controls Aether Studio replay recording and privacy defaults. */
public final class AetherStudioModule extends AbstractModule {

    public static final String ID = "studio_replay";

    public AetherStudioModule() {
        super(ModuleMetadata.builder(ID, "Aether Studio")
            .category(ModuleCategory.INTERFACE)
            .description("Bounded replay recording, instant replay ring, and studio manager")
            .build());
        addBool("autoRecord", "Auto-Record Multiplayer", false);
        addNumber("instantReplaySeconds", "Instant Replay Window (s)", 60, 15, 300, 15);
        addBool("privacyMaskNames", "Mask Names in Export", false);
    }
}
