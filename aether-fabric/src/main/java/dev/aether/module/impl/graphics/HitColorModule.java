package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Hit Color module - changes the colour of the flash on a damaged entity.
 * <p>
 * In 1.8.9 the flash comes from the brightness colour in {@code RendererLivingEntity.setBrightness}.
 * {@code HitColorMixin} replaces the vanilla red (1, 0, 0 at 30 % strength) with this module's
 * colour and strength while the module is on.
 */
public class HitColorModule extends AbstractModule {

    public static final String ID = "hit_color";

    public HitColorModule() {
        super(ModuleMetadata.builder(ID, "Hit Color")
            .category(ModuleCategory.GRAPHICS)
            .description("Colour of the flash on a damaged entity")
            .build());
        addColor("color", "Flash Color", 0xFFFF0000)
            .description("Colour of the hurt flash");
        addNumber("alpha", "Flash Strength %", 30, 0, 100, 1)
            .description("Strength of the flash, as a percentage");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
