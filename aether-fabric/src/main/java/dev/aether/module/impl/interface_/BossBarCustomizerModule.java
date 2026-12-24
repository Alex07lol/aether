package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Customizes boss bar dimensions, colors, scale, and health percentage display. */
public final class BossBarCustomizerModule extends AbstractModule {

    public static final String ID = "interface_bossbar_customizer";

    public BossBarCustomizerModule() {
        super(ModuleMetadata.builder(ID, "Boss Bar Customizer")
            .category(ModuleCategory.INTERFACE)
            .description("Customize boss bar colors, size, scale, and health percentage")
            .build());
        addNumber("scalePercent", "Scale (%)", 100, 50, 150, 5);
        addNumber("width", "Bar Width", 182, 100, 260, 4);
        addNumber("height", "Bar Height", 5, 3, 12, 1);
        addColor("barColor", "Bar Color", 0xFF6495ED);
        addColor("bgColor", "Background Color", 0xAA101216);
        addBool("showPercent", "Show Health %", true);
        addNumber("offsetY", "Offset Y", 12, 2, 120, 2);
    }
}
