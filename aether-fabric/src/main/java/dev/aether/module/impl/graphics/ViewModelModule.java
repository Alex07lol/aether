package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * View Model module - first-person hand options.
 * <p>
 * Hide Hand skips the first-person hand draw. Hand X, Y and Z move the held item in the hand
 * space, and Hand Scale changes its size. The transform is applied in {@code ItemRendererMixin}
 * just before the held item is drawn.
 */
public class ViewModelModule extends AbstractModule {

    public static final String ID = "view_model";

    public ViewModelModule() {
        super(ModuleMetadata.builder(ID, "View Model")
            .category(ModuleCategory.GRAPHICS)
            .description("First-person hand options")
            .build());
        addBool("hideHand", "Hide Hand", false)
            .description("Do not draw the held item and the hand in first person");
        addNumber("handX", "Hand X", 0, -100, 100, 5)
            .description("Move the held item left or right");
        addNumber("handY", "Hand Y", 0, -100, 100, 5)
            .description("Move the held item up or down");
        addNumber("handZ", "Hand Z", 0, -100, 100, 5)
            .description("Move the held item forward or back");
        addNumber("handScale", "Hand Scale %", 100, 25, 200, 5)
            .description("Size of the held item in percent; 100 is vanilla");
        addNumber("roll", "Hand Roll", 0, -90, 90, 5);
        addNumber("swingRoll", "Extra Swing Roll", 0, -90, 90, 5);
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
