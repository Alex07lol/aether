package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Name Tag module - controls overhead name tags.
 * <p>
 * While the module is enabled, Show Name Tags = true draws custom labels for the entities
 * vanilla would label and cancels only the matching vanilla label. Show Name Tags = false hides
 * all overhead labels while the module remains enabled. When the module is disabled vanilla
 * labels are unchanged. Name Tag in 3rd Person shows your own label in third person, Disable
 * Player Name Tags hides all player labels, Opacity and Y Offset move the label style, and
 * Hide While Sneaking, Scale, Show Armor, Show Background, Text Color and Background Color
 * control the rest of the label.
 */
public class NameTagModule extends AbstractModule {

    public static final String ID = "nametag";

    public NameTagModule() {
        super(ModuleMetadata.builder(ID, "Name Tag")
            .category(ModuleCategory.GRAPHICS)
            .description("Control overhead name tags")
            .build());

        addBool("show", "Show Name Tags", true)
            .description("Draw overhead name tags; turning this off hides all labels while the module stays on");
        addBool("selfThirdPerson", "Name Tag in 3rd Person", true)
            .description("Show your own name tag while in third person");
        addBool("disablePlayerTags", "Disable Player Name Tags", false)
            .description("Hide every player name tag, including your own");
        addNumber("opacity", "Opacity", 255, 0, 255, 5)
            .description("Opacity of the name tag text and background");
        addNumber("yOffset", "Vertical Offset", 0, -20, 40, 1)
            .description("Move labels up or down, in label pixels");
        addNumber("scale", "Scale %", 100, 50, 150, 5)
            .description("Size of overhead name tags, in percent; 100% is the vanilla size");
        addBool("hideSneaking", "Hide While Sneaking", false)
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
