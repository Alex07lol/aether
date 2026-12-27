package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.movement.ZoomModule;
import net.minecraft.client.Minecraft;

/**
 * Mouse wheel handling for {@link ZoomModule}. Called from {@code MinecraftMixin} in the mouse
 * loop. When the module is on and Scroll To Zoom is on, the wheel changes the Zoom Level and
 * the wheel event is consumed so the hotbar does not change slots at the same time.
 */
public final class ZoomScroll {

    private ZoomScroll() {
    }

    /** Returns true when the wheel event was used for zoom and must not reach the hotbar. */
    public static boolean onWheel(int wheel) {
        if (wheel == 0) {
            return false;
        }
        AbstractModule module = AbstractModule.getModule(ZoomModule.ID);
        Minecraft mc = Minecraft.getMinecraft();
        if (module == null || !module.isEnabled() || mc == null || mc.thePlayer == null
            || mc.currentScreen != null || !module.boolValue("scrollZoom", true)
            || !ZoomModule.isHoldingKey(mc, module)) {
            return false;
        }
        int current = module.intValue("zoomPercent", 55);
        int min = Math.max(5, Math.min(100, module.intValue("minZoom", 15)));
        int max = Math.max(min, Math.min(100, module.intValue("maxZoom", 90)));
        int step = Math.max(1, module.intValue("scrollStep", 5));
        int direction = wheel > 0 ? -1 : 1;
        int next = Math.max(min, Math.min(max, current + direction * step));
        if (next != current) {
            module.setNumberValue("zoomPercent", next);
        }
        return true;
    }
}
