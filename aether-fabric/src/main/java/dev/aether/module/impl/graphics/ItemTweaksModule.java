package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Dropped Item Tweaks module - size and bobbing of dropped items, and the size of the held item.
 * <p>
 * {@code RenderEntityItemMixin} scales dropped items and can stop their up-and-down bobbing.
 * {@code ItemRendererMixin} scales the first-person held item. The spin of dropped items stays
 * with the Item Physics module.
 */
public class ItemTweaksModule extends AbstractModule {

    public static final String ID = "item_tweaks";

    public ItemTweaksModule() {
        super(ModuleMetadata.builder(ID, "Dropped Item Tweaks")
            .category(ModuleCategory.GRAPHICS)
            .description("Size and bobbing of dropped items, and the held item size")
            .build());
        addNumber("size", "Dropped Item Size %", 100, 25, 300, 5)
            .description("Size of dropped items as a percentage of vanilla; 100 is vanilla");
        addBool("holdStill", "Hold Items Still", false)
            .description("Dropped items stop bobbing up and down");
        addNumber("heldSize", "Held Item Size %", 100, 25, 200, 5)
            .description("Size of the first-person held item as a percentage of vanilla; 100 is vanilla");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
