package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Block overlay module - draws a coloured outline around the block in view.
 * <p>
 * Ported from the Forge Aether PvP modules. {@code RenderGlobalMixin} replaces vanilla's
 * {@code drawSelectionBox} with this module's colour and line width while it is on.
 */
public class BlockOverlayModule extends AbstractModule {

    public static final String ID = "block_overlay";

    public BlockOverlayModule() {
        super(ModuleMetadata.builder(ID, "Block Overlay")
            .category(ModuleCategory.PVP)
            .description("Coloured outline around the block you are looking at")
            .build());
        addColor("color", "Outline Color", 0x8852BEEB)
            .description("Outline colour, with alpha");
        addNumber("thickness", "Thickness", 2, 1, 8, 1)
            .description("Outline line width (1-8)");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
