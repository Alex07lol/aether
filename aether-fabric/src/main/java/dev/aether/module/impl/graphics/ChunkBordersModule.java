package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Chunk Borders module - draws the edges of nearby chunks in the world.
 * <p>
 * {@code ChunkBordersRenderer} draws vertical lines on the 16-block chunk grid and a flat
 * 16-block grid at the player's feet level. Vertical Lines and Feet Grid turn each part on or
 * off. Inner Lines draws a 2-block grid on the four walls of your current chunk in the inner
 * colour. It is called from the world render hook in {@code EntityRendererMixin}.
 */
public class ChunkBordersModule extends AbstractModule {

    public static final String ID = "chunk_borders";

    public ChunkBordersModule() {
        super(ModuleMetadata.builder(ID, "Chunk Borders")
            .category(ModuleCategory.GRAPHICS)
            .description("Draw chunk edges in the world")
            .build());
        addColor("color", "Line Color", 0xFF3F76E4)
            .description("Colour of the chunk border lines, with alpha");
        addNumber("radius", "Chunks Around You", 2, 1, 4, 1)
            .description("How many chunks out from you the borders are drawn (1-4)");
        addNumber("lineWidth", "Line Width", 2, 1, 5, 1)
            .description("Chunk border line width (1-5)");
        addBool("vertical", "Vertical Lines", true)
            .description("Draw the vertical chunk edges");
        addBool("feetGrid", "Feet Grid", true)
            .description("Draw the flat chunk grid at your feet level");
        addBool("innerLines", "Inner Lines", false)
            .description("Draw a 2-block grid on the walls of your current chunk");
        addColor("innerColor", "Inner Line Color", 0xFFFFFF00)
            .description("Colour of the inner wall lines, with alpha");
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
