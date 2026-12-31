package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * UI Blur module - blurs the game view behind an open GUI screen.
 * <p>
 * {@code UiBlurRenderer} copies the finished world frame in the game framebuffer, runs a
 * two-pass blur over it and draws the result back before the screen is drawn. Blur Amount
 * scales the strength from 0 (off) to 100 percent; Blur Radius sets the spread of the blur.
 */
public class UiBlurModule extends AbstractModule {

    public static final String ID = "ui_blur";

    public UiBlurModule() {
        super(ModuleMetadata.builder(ID, "UI Blur")
            .category(ModuleCategory.GRAPHICS)
            .description("Blur the world behind open GUI screens")
            .build());

        addNumber("amount", "Blur Amount %", 52, 0, 100, 4)
            .description("Strength of the blur, in percent; 0 turns the blur off");
        addNumber("radius", "Blur Radius", 5, 0, 20, 1)
            .description("Spread of the blur in pixels (0-20, zero disables the pass)");
        addBool("quarter_resolution", "Quarter Resolution (Integrated GPU)", false);
        addBool("half_resolution", "Half Resolution", false);
        addKeybind("keybind", "Keybind", Keyboard.KEY_K);
    }
}
