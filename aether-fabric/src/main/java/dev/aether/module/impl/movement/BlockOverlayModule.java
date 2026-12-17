package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Block overlay module - draws a coloured outline and optional fill around the block in view.
 * <p>
 * {@code RenderGlobalMixin} replaces vanilla's {@code drawSelectionBox} with this module's
 * outline and fill while it is on. Outline and Fill can be turned on or off separately, and
 * Through Walls draws the overlay even when the block is behind other blocks.
 */
public class BlockOverlayModule extends AbstractModule {

    public static final String ID = "block_overlay";

    public BlockOverlayModule() {
        super(ModuleMetadata.builder(ID, "Block Overlay")
            .category(ModuleCategory.PVP)
            .description("Coloured outline and fill around the block you are looking at")
            .build());
        addBool("outline", "Outline", true)
            .description("Draw the outline around the block");
        addColor("color", "Outline Color", 0x8852BEEB)
            .description("Outline colour, with alpha");
        addNumber("thickness", "Thickness", 2, 1, 8, 1)
            .description("Outline line width (1-8)");
        addBool("fill", "Fill", false)
            .description("Draw a translucent fill over the block faces");
        addColor("fillColor", "Fill Color", 0x4452BEEB)
            .description("Fill colour, with alpha");
        addBool("throughWalls", "Through Walls", false)
            .description("Draw the overlay through other blocks");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
