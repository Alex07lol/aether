package dev.aether.module.impl.movement;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

import org.lwjgl.input.Keyboard;

/**
 * Zoom module - zoomed viewing with an eased field of view.
 * <p>
 * Ported from the Forge Aether PvP modules. {@code EntityRendererMixin} multiplies the field of
 * view by the Zoom Level while the module is on. With Smooth Zoom on, {@code SmoothFov} eases
 * the field of view toward the target value, so zoom in, zoom out and sprint or bow changes
 * glide instead of snapping. With Scroll To Zoom on, the mouse wheel changes the Zoom Level
 * between the Minimum and Maximum values while you zoom. The saved FOV setting is never changed.
 */
public class ZoomModule extends AbstractModule {

    public static final String ID = "zoom";

    public ZoomModule() {
        super(ModuleMetadata.builder(ID, "Zoom")
            .category(ModuleCategory.PVP)
            .description("Zoom in on the game world")
            .build());

        addNumber("zoomPercent", "Zoom Level", 55, 5, 100, 5)
            .description("Field of view while zoom is enabled, as a percentage");
        addBool("scrollZoom", "Scroll To Zoom", true)
            .description("Use the mouse wheel to change the zoom level while zoomed");
        addNumber("minZoom", "Minimum Zoom Level", 15, 5, 100, 5)
            .description("Smallest zoom percentage the mouse wheel can reach");
        addNumber("maxZoom", "Maximum Zoom Level", 90, 5, 100, 5)
            .description("Largest zoom percentage the mouse wheel can reach");
        addNumber("scrollStep", "Scroll Step", 5, 1, 25, 1)
            .description("How much one mouse wheel step changes the zoom level");
        addBool("smooth", "Smooth Zoom and FOV", true)
            .description("Ease the field of view instead of snapping it");
        addNumber("easeMs", "Ease Time (ms)", 150, 20, 500, 10)
            .description("Time to close most of the field of view change in milliseconds");
        addKeybind("keybind", "Keybind", Keyboard.KEY_C);
    }

    public static boolean isHoldingKey(net.minecraft.client.Minecraft mc, AbstractModule module) {
        if (mc == null || mc.currentScreen != null || module == null || !module.isEnabled()) return false;
        int key = module.keybind();
        return key > Keyboard.KEY_NONE && Keyboard.isCreated() && Keyboard.isKeyDown(key);
    }
}
