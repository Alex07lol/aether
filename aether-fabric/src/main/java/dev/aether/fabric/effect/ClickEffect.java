package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ClickEffectModule;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.ScaledResolution;
import org.lwjgl.input.Mouse;

/**
 * Draws the Click Effect rings. One ring is started for each mouse button press; it grows from
 * the pointer and fades over the module's duration. Dots on the ring are drawn with
 * {@link Gui#drawRect}, so no texture or shader is needed.
 * <p>
 * Clicks are reported by the mouse click hooks in {@code MinecraftMixin}, not polled from the
 * button state: a short click can press and release between two frames, and polling would miss it.
 */
public final class ClickEffect {

    private static final int DOTS = 32;
    private static final List<Ring> RINGS = new ArrayList<Ring>();
    private static boolean rightHeld;

    private ClickEffect() {
    }

    /** Called by the left-click hook; adds a ring unless the module is off. */
    public static void leftClick() {
        addRing();
    }

    /** Called by the right-click hook; skips the repeated use calls while the button is held. */
    public static void rightClick() {
        if (rightHeld) {
            return;
        }
        rightHeld = true;
        addRing();
    }

    /** Called for each button press handled by an open GUI screen; places the ring at the pointer. */
    public static void screenClick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        float x = Mouse.getEventX() * resolution.getScaledWidth() / (float) mc.displayWidth;
        float y = resolution.getScaledHeight()
            - Mouse.getEventY() * resolution.getScaledHeight() / (float) mc.displayHeight - 1.0F;
        addRingAt(x, y);
    }

    private static void addRing() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        ScaledResolution resolution = new ScaledResolution(mc);
        // In game the pointer is grabbed and hidden, so the mouse is the crosshair at the centre.
        addRingAt(resolution.getScaledWidth() / 2.0F, resolution.getScaledHeight() / 2.0F);
    }

    private static void addRingAt(float x, float y) {
        AbstractModule module = AbstractModule.getModule(ClickEffectModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        Ring ring = new Ring();
        ring.x = x;
        ring.y = y;
        ring.start = System.currentTimeMillis();
        ring.color = module.intValue("color", 0xFFFFFFFF);
        RINGS.add(ring);
    }

    /** Draws active rings in screen space and drops rings that have finished. */
    public static void render(Minecraft mc, ScaledResolution resolution) {
        if (!Mouse.isButtonDown(1)) {
            rightHeld = false;
        }
        AbstractModule module = AbstractModule.getModule(ClickEffectModule.ID);
        if (module == null || !module.isEnabled()) {
            RINGS.clear();
            return;
        }
        long now = System.currentTimeMillis();
        int duration = Math.max(1, module.intValue("duration", 300));
        float maxRadius = module.intValue("radius", 14);
        for (Iterator<Ring> it = RINGS.iterator(); it.hasNext(); ) {
            Ring ring = it.next();
            float progress = (now - ring.start) / (float) duration;
            if (progress >= 1.0F) {
                it.remove();
                continue;
            }
            float radius = 1.0F + progress * maxRadius;
            int baseAlpha = ring.color >>> 24 & 255;
            int alpha = (int) (baseAlpha * (1.0F - progress));
            int argb = alpha << 24 | ring.color & 0xFFFFFF;
            for (int i = 0; i < DOTS; i++) {
                double angle = Math.PI * 2.0D * i / DOTS;
                int px = (int) Math.round(ring.x + Math.cos(angle) * radius);
                int py = (int) Math.round(ring.y + Math.sin(angle) * radius);
                Gui.drawRect(px - 1, py - 1, px + 1, py + 1, argb);
            }
        }
    }

    private static final class Ring {
        float x;
        float y;
        long start;
        int color;
    }
}
