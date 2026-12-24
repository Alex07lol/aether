package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Snaplook module - hold the key to see yourself in third person, like CloudClient's Snaplook.
 * <p>
 * Enable the module, then hold its key (default B) to switch to third person; releasing the key
 * restores the previous view. The state lives in {@code SnaplookState}.
 */
public class SnaplookModule extends AbstractModule {

    public static final String ID = "snaplook";

    public SnaplookModule() {
        super(ModuleMetadata.builder(ID, "Snaplook")
            .category(ModuleCategory.PVP)
            .description("Hold the key to see yourself in third person")
            .build());

        addKeybind("keybind", "Hold Key", Keyboard.KEY_B);
    }
}
