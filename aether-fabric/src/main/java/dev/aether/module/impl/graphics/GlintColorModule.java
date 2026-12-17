package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Glint Color module - changes the enchantment shine on enchanted items.
 * <p>
 * Colour picks the tint; Strength scales the tint brightness from 0 to 300 percent; No Glint
 * hides the shine entirely. {@code GlintTint} builds a coloured copy of the vanilla glint
 * texture and {@code RenderItemMixin} draws it in place of the vanilla one. Armour glint is
 * drawn by a different class and is not changed by this module.
 */
public class GlintColorModule extends AbstractModule {

    public static final String ID = "glint_color";

    public GlintColorModule() {
        super(ModuleMetadata.builder(ID, "Glint Color")
            .category(ModuleCategory.GRAPHICS)
            .description("Colour the enchantment shine, or turn it off")
            .build());
        addColor("color", "Glint Color", 0xFF7C5CFF)
            .description("Tint of the enchantment glint on items");
        addNumber("strength", "Strength %", 100, 0, 300, 5)
            .description("Brightness of the glint tint, in percent; 100 is the plain colour");
        addBool("noGlint", "No Glint", false)
            .description("Hide the enchantment glint completely");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
