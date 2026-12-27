package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Illuminates nearby surroundings from held and dropped light-emitting items. */
public final class DynamicLightsModule extends AbstractModule {

    public static final String ID = "dynamic_lights";

    public DynamicLightsModule() {
        super(ModuleMetadata.builder(ID, "Dynamic Lights")
            .category(ModuleCategory.GRAPHICS)
            .description("Held torches, glowstone, and burning entities emit client-side light")
            .build());
        addChoice("mode", "Mode", "Fast", "Off", "Fast", "Fancy");
    }
}
