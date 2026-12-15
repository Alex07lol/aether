package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Click Effect module - draws a small ring at the mouse pointer on each click.
 * <p>
 * {@code ClickEffect} watches the mouse buttons in the HUD pass and draws an expanding,
 * fading ring through the game's own rectangle drawing, so it works on OpenGL and Vulkan.
 */
public class ClickEffectModule extends AbstractModule {

    public static final String ID = "click_effect";

    public ClickEffectModule() {
        super(ModuleMetadata.builder(ID, "Click Effect")
            .category(ModuleCategory.GRAPHICS)
            .description("Small ring at the mouse on click")
            .build());
        addColor("color", "Ring Color", 0xFFFFFFFF)
            .description("Ring colour, with alpha");
        addNumber("radius", "Ring Size", 14, 4, 32, 1)
            .description("Largest radius of the ring in screen pixels (4-32)");
        addNumber("duration", "Duration (ms)", 300, 100, 800, 20)
            .description("Time the ring takes to expand and fade in milliseconds");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
