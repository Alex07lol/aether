package dev.aether.module.impl.interface_;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/** Displays enchantment levels with Arabic numerals (e.g. Sharpness 5) instead of Roman numerals. */
public final class NumericalEnchantsModule extends AbstractModule {

    public static final String ID = "interface_numerical_enchants";

    public NumericalEnchantsModule() {
        super(ModuleMetadata.builder(ID, "Numerical Enchants")
            .category(ModuleCategory.INTERFACE)
            .description("Format enchantment levels using Arabic numerals")
            .build());
    }

    public static String formatLevel(int level) {
        if (level <= 0) return "";
        return Integer.toString(level);
    }
}
