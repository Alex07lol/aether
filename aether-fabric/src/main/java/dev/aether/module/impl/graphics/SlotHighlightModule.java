package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.module.ClientModule.ModuleCategory;

public final class SlotHighlightModule extends AbstractModule {
    private static SlotHighlightModule instance;
    public SlotHighlightModule() {
        super(ModuleMetadata.builder("slot_highlight", "Inventory Highlight")
                .category(ModuleCategory.GRAPHICS)
                .description("Customize the hovered inventory slot without moving items or click targets.").build());
        addColor("color", "Tint", 0xFF79BEFF);
        addNumber("alpha", "Opacity (%)", 45, 0, 100, 5);
        addBool("pulse", "Pulse", false);
        instance = this;
    }
    public static int tint(int original) {
        SlotHighlightModule m = instance;
        if (m == null || !m.isEnabled()) return original;
        double opacity = m.intValue("alpha", 45) / 100.0;
        if (m.boolValue("pulse", false)) opacity *= 0.8 + 0.2 * Math.sin(System.nanoTime() * 4e-9);
        return ((int)Math.round(255 * opacity) << 24) | (m.intValue("color", 0xFF79BEFF) & 0xFFFFFF);
    }
}
