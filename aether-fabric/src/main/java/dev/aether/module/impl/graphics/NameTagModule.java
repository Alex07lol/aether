package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Name Tag module - controls overhead name tags.
 * <p>
 * Show Name Tags turns overhead labels on or off while the module is enabled. Scale changes the
 * label size, Hide While Sneaking hides the label of sneaking players, Show Armor adds the
 * armour value, and Show Background, Text Color and Background Color style the label. The
 * custom labels are drawn by {@code NameTagRenderer}; {@code RenderNameMixin} suppresses the
 * vanilla label while the module is on.
 */
public class NameTagModule extends AbstractModule {

    public static final String ID = "nametag";

    public NameTagModule() {
        super(ModuleMetadata.builder(ID, "Name Tag")
            .category(ModuleCategory.GRAPHICS)
            .description("Control overhead name tags")
            .build());

        addBool("show", "Show Name Tags", false)
            .description("Show overhead name tags while this module is enabled");
        addNumber("scale", "Scale %", 100, 50, 150, 5)
            .description("Size of overhead name tags, in percent");
        addBool("hideSneaking", "Hide While Sneaking", true)
            .description("Hide the name tag of a sneaking player");
        addBool("showBackground", "Show Background", true)
            .description("Draw a background box behind the name tag");
        addColor("textColor", "Text Color", 0xFFFFFFFF)
            .description("Colour of the name tag text");
        addColor("backgroundColor", "Background Color", 0x6F000000)
            .description("Colour of the name tag background box");
        addBool("showArmor", "Show Armor Value", false)
            .description("Add the entity's armour value to the name tag");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
