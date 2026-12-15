package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Chunk Borders module - draws the edges of nearby chunks in the world.
 * <p>
 * {@code ChunkBordersRenderer} draws vertical lines on the 16-block chunk grid and a flat
 * 16-block grid at the player's feet level. It is called from the world render hook in
 * {@code EntityRendererMixin}. Useful for building and for finding chunk boundaries.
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
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
