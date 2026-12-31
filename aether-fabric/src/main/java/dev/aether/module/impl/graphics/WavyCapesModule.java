package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

public final class WavyCapesModule extends AbstractModule {
    public static final String ID = "wavy_capes";

    public WavyCapesModule() {
        super(ModuleMetadata.builder(ID, "Wavy Capes")
            .category(ModuleCategory.GRAPHICS)
            .description("Add flowing cloth motion to visible capes")
            .build());
        addNumber("strength", "Wave strength", 60, 0, 100, 5);
        addNumber("speed", "Wave speed %", 100, 25, 200, 5);
        addBool("others", "Animate other players", true)
            .description("Animate nearby players' capes within 32 blocks");
    }
}
