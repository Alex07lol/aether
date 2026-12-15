package dev.aether.module.impl.graphics;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Clear Water module - removes the water overlay drawn over the screen while the player's eyes
 * are in water.
 * <p>
 * {@code ItemRendererMixin} cancels {@code ItemRenderer.renderWaterOverlayTexture} while the
 * module is on. This removes the overlay picture only; water blocks and underwater fog are not
 * changed.
 */
public class ClearWaterModule extends AbstractModule {

    public static final String ID = "clear_water";

    public ClearWaterModule() {
        super(ModuleMetadata.builder(ID, "Clear Water")
            .category(ModuleCategory.GRAPHICS)
            .description("Removes the water overlay over the screen underwater")
            .build());
        addKeybind("keybind", "Keybind", Keyboard.KEY_NONE);
    }
}
