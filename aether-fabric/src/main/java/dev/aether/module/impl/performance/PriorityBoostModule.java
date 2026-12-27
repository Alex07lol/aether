package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Raises Windows process and game thread priority to Above Normal to reduce background stutter. */
public final class PriorityBoostModule extends AbstractModule {

    public static final String ID = "priority_boost";

    public PriorityBoostModule() {
        super(ModuleMetadata.builder(ID, "Priority Boost")
            .category(ModuleCategory.PERFORMANCE)
            .description("Sets Windows process priority to Above Normal to reduce frame-time spikes")
            .build());
    }
}
