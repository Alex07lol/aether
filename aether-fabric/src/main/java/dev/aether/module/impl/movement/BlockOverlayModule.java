package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Block overlay module - shows block outlines or information overlay.
 * <p>
 * Ported from the Forge Aether PvP modules. Useful for PvP and block placement.
 */
public class BlockOverlayModule extends AbstractModule {

    public static final String ID = "block_overlay";

    public BlockOverlayModule() {
        super(ModuleMetadata.builder(ID, "Block Overlay")
            .category(ModuleCategory.PVP)
            .description("Block outline and information display")
            .build());

        addKeybind("keybind", "Keybind", Keyboard.KEY_M);
    }
}
