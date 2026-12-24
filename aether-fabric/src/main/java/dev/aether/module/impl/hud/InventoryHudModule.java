package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Displays the 27-slot main inventory grid on the HUD without opening the inventory. */
public final class InventoryHudModule extends AbstractModule {

    public static final String ID = "hud_inventory";

    public InventoryHudModule() {
        super(ModuleMetadata.builder(ID, "Inventory HUD")
            .category(ModuleCategory.HUD)
            .description("Show your main inventory grid on the HUD")
            .build());
        addNumber("xPercent", "X Position (%)", 1, 0, 100, 1);
        addNumber("yPercent", "Y Position (%)", 72, 0, 100, 1);
        addNumber("scalePercent", "Scale (%)", 90, 50, 150, 5);
        addBool("background", "Show Background", true);
        addColor("backgroundColor", "Background Color", 0x99101216);
    }
}
