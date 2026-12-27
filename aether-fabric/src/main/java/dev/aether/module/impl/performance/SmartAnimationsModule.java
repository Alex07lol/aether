package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Skips animated texture uploads for sprites not recently seen in active terrain renders. */
public final class SmartAnimationsModule extends AbstractModule {

    public static final String ID = "smart_animations";

    public SmartAnimationsModule() {
        super(ModuleMetadata.builder(ID, "Smart Animations")
            .category(ModuleCategory.PERFORMANCE)
            .description("Animates only textures currently observed in rendered world geometry")
            .build());
    }
}
