package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Hitbox module - draws a box around living entities. Visual only: nothing here changes what the
 * client sends to the server.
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
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
