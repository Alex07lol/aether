package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * View Model module - first-person hand options. This port covers Hide Hand: the held item and
 * the hand are not drawn in first person. The height and offset sliders from the plan are not in
 * yet.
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
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
