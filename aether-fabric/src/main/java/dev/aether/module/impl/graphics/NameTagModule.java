package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Name Tag module - controls name tag rendering.
 * <p>
 * Show Name Tags turns overhead labels on or off while the module is enabled. Scale changes the
 * label size and Hide While Sneaking hides the label of sneaking players. Both are applied in
 * {@code RenderNameMixin}.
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
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
