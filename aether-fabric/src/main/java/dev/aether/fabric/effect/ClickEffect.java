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
 */
public final class ClickEffect {

    private static final int DOTS = 32;
    private static final List<Ring> RINGS = new ArrayList<Ring>();
    private static boolean prevLeft;
    private static boolean prevRight;

    private ClickEffect() {
    }

    /** Polls the mouse buttons and draws active rings in screen space. */
    public static void render(Minecraft mc, ScaledResolution resolution) {
        boolean left = Mouse.isButtonDown(0);
        boolean right = Mouse.isButtonDown(1);
        boolean pressed = (left && !prevLeft) || (right && !prevRight);
        prevLeft = left;
        prevRight = right;

        AbstractModule module = AbstractModule.getModule(ClickEffectModule.ID);
        if (module == null || !module.isEnabled()) {
            RINGS.clear();
            return;
        }
        long now = System.currentTimeMillis();
        if (pressed && mc.displayWidth > 0 && mc.displayHeight > 0) {
            Ring ring = new Ring();
            ring.x = Mouse.getX() * (float) resolution.getScaledWidth() / mc.displayWidth;
            ring.y = resolution.getScaledHeight()
                - Mouse.getY() * (float) resolution.getScaledHeight() / mc.displayHeight - 1;
            ring.start = now;
            ring.color = module.intValue("color", 0xFFFFFFFF);
            RINGS.add(ring);
        }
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
