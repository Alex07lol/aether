package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Name Tag module - controls name tag rendering.
 * <p>
 * Ported from the Forge Aether GraphicsModules. Shows/hides name tags.
 */
public class NameTagModule extends AbstractModule {

    public static final String ID = "nametag";

    public NameTagModule() {
        super(ModuleMetadata.builder(ID, "Name Tag")
            .category(ModuleCategory.GRAPHICS)
            .description("Hide overhead name tags without changing the HUD")
            .build());

        addBool("show", "Show Name Tags", false)
            .description("Show overhead name tags while this module is enabled");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
