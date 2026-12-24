package dev.aether.menu.comp;

import dev.aether.ui.UiCanvas;
import dev.aether.ui.UiTheme;

/**
 * Compact pill toggle switch: 28x15 logical px (scalable), using the theme's
 * {@code toggleOff} (#383D46) and {@code toggleOn} (#6495ED) tokens with a
 * crisp white knob. Supports both stateful single-control usage and stateless
 * per-card animated progress.
 */
public final class UiToggle {

    public static final float TRACK_W = 28.0F;
    public static final float TRACK_H = 15.0F;
    private static final float KNOB = 11.0F;

    private final dev.aether.ui.UiMotion fill = new dev.aether.ui.UiMotion(0.0F, 18.0F);

    /** Advances the internal animation; use for single-instance controls. */
    public void update(boolean on) {
        fill.target(on ? 1.0F : 0.0F);
        fill.update();
    }

    /** Draws using the internal animation state. */
    public void draw(float x, float y, float scale, boolean on, boolean hover) {
        drawProgress(x, y, scale, fill.value(), hover);
    }

    /** Draws using an explicit animation progress {@code 0..1} (safe for lists/grids). */
    public void drawProgress(float x, float y, float scale, float progress, boolean hover) {
        float t = Math.max(0.0F, Math.min(1.0F, progress));
        float w = TRACK_W * scale;
        float h = TRACK_H * scale;
        float radius = h / 2.0F;

        int offColor = hover ? UiTheme.blend(UiTheme.toggleOff(), UiTheme.text(), 0.08F) : UiTheme.toggleOff();
        int onColor = hover ? UiTheme.blend(UiTheme.toggleOn(), 0xFFFFFFFF, 0.08F) : UiTheme.toggleOn();
        int trackColor = UiTheme.blend(offColor, onColor, t);
        UiCanvas.roundRect(x, y, w, h, radius, trackColor);

        float travel = (TRACK_W - KNOB - 4.0F) * scale;
        float knobX = x + 2.0F * scale + travel * t;
        float knobY = y + (h - KNOB * scale) / 2.0F;
        int knobColor = t > 0.5F ? 0xFFF8FAFC : UiTheme.text();
        UiCanvas.circle(knobX + KNOB * scale / 2.0F, knobY + KNOB * scale / 2.0F,
            KNOB * scale / 2.0F, knobColor);
    }

    /** Hit test in GUI pixels at the same coordinates draw used (scale included). */
    public boolean hits(float x, float y, float scale, double mx, double my) {
        return mx >= x && mx < x + TRACK_W * scale && my >= y && my < y + TRACK_H * scale;
    }
}
