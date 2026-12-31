package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Custom Crosshair module - replaces the default crosshair with a custom one.
 * <p>
 * Shape picks Cross, Dot or Circle; Show Dot adds a centre dot to the Cross and Circle shapes.
 * Outline draws a one-pixel border around every bar in the outline colour. Hide In Third Person
 * keeps the custom crosshair out of third-person view.
 */
public class CustomCrosshairModule extends AbstractModule {

    public static final String ID = "custom_crosshair";

    public CustomCrosshairModule() {
        super(ModuleMetadata.builder(ID, "Custom Crosshair")
            .category(ModuleCategory.GRAPHICS)
            .description("Custom crosshair design")
            .build());

        addChoice("shape", "Shape", "Cross", "Cross", "Dot", "Circle", "Square", "T")
            .description("Crosshair shape");
        addNumber("size", "Arm Length", 8, 1, 24, 1)
            .description("Length of each crosshair arm");
        addNumber("gap", "Center Gap", 4, 0, 12, 1)
            .description("Space between the crosshair arms");
        addNumber("thickness", "Thickness", 1, 1, 8, 1)
            .description("Crosshair line thickness");
        addColor("color", "Color", 0xFFFFFFFF)
            .description("Crosshair color");
        addNumber("dotSize", "Dot Size (0 = Match)", 0, 0, 8, 1);
        addNumber("offsetX", "Horizontal Offset", 0, -20, 20, 1);
        addNumber("offsetY", "Vertical Offset", 0, -20, 20, 1);
        addBool("showDot", "Show Dot", false)
            .description("Draw a dot in the centre of the crosshair");
        addBool("outline", "Outline", false)
            .description("Draw a one-pixel outline around the crosshair");
        addColor("outlineColor", "Outline Color", 0xFF000000)
            .description("Colour of the crosshair outline");
        addBool("hideThirdPerson", "Hide In Third Person", true)
            .description("Do not draw the custom crosshair in third-person view");
        addKeybind("keybind", "Keybind", Keyboard.KEY_G);
    }
}
