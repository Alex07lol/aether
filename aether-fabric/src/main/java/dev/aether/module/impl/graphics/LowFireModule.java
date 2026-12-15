package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Low Fire module - stops the first-person fire overlay from covering the screen.
 * <p>
 * When Hide First-Person Fire is on, {@code ItemRendererMixin} cancels the fire draw in
 * {@code ItemRenderer.renderFireInFirstPerson}. Burning blocks and mobs still render their fire.
 */
public class LowFireModule extends AbstractModule {

    public static final String ID = "low_fire";

    public LowFireModule() {
        super(ModuleMetadata.builder(ID, "Low Fire")
            .category(ModuleCategory.GRAPHICS)
            .description("Hide the fire overlay in first person")
            .build());
        addBool("hideFire", "Hide First-Person Fire", true)
            .description("Do not draw the fire overlay over the player's view");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
