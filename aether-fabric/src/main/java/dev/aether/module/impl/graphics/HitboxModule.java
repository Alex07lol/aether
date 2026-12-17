package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Hitbox module - draws a box around living entities. Visual only: nothing here changes what the
 * client sends to the server.
 * <p>
 * Eye Height draws a thin box at the entity's eye level; Look Vector draws a line from the eyes
 * along the entity's look direction.
 */
public class HitboxModule extends AbstractModule {

    public static final String ID = "hitbox";

    public HitboxModule() {
        super(ModuleMetadata.builder(ID, "Hitbox")
            .category(ModuleCategory.GRAPHICS)
            .description("Draw the hitbox of living entities")
            .build());
        addColor("color", "Hitbox Color", 0xFF00FF00)
            .description("Line colour of the hitboxes");
        addBool("playersOnly", "Players Only", true)
            .description("Draw hitboxes for other players only, not for mobs");
        addNumber("lineWidth", "Line Width", 2, 1, 5, 1)
            .description("Hitbox line width (1-5)");
        addBool("eyeHeight", "Eye Height", false)
            .description("Draw a thin box at the entity's eye height");
        addBool("lookVector", "Look Vector", false)
            .description("Draw a line along the entity's look direction");
        addColor("lookColor", "Look Vector Color", 0xFF00AAFF)
            .description("Colour of the look vector line");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
