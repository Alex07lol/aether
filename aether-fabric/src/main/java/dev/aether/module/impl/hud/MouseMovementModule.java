package dev.aether.module.impl.hud;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Passive mouse movement visualizer inspired by Luka Client's MouseMovementModule.
 * Uses a fixed-size ring buffer with zero allocations per input event.
 */
public final class MouseMovementModule extends AbstractModule {

    public static final String ID = "hud_mouse_movement";
    private static final int TRAIL_CAPACITY = 16;

    private final float[] trailX = new float[TRAIL_CAPACITY];
    private final float[] trailY = new float[TRAIL_CAPACITY];
    private int trailHead;
    private int trailCount;
    private float smoothDx;
    private float smoothDy;

    public MouseMovementModule() {
        super(ModuleMetadata.builder(ID, "Mouse Movement")
            .category(ModuleCategory.HUD)
            .description("Visualize mouse direction, velocity, trail, and clicks")
            .build());
        addNumber("xPercent", "Horizontal Position", 82, 0, 100, 1);
        addNumber("yPercent", "Vertical Position", 72, 0, 100, 1);
        addNumber("scalePercent", "Scale (%)", 100, 50, 200, 10);
        addNumber("sensitivity", "Visual Sensitivity", 100, 25, 300, 25);
        addNumber("smoothing", "Smoothing (%)", 45, 0, 90, 5);
        addBool("showTrail", "Show Trail", true);
        addBool("showClicks", "Show LMB / RMB", true);
        addColor("color", "Accent Color", 0xFF6495ED);
        addBool("background", "Background", true);
    }

    public void recordDelta(int dx, int dy) {
        if (!isEnabled()) return;
        float sens = intValue("sensitivity", 100) / 100.0F;
        float alpha = 1.0F - (intValue("smoothing", 45) / 100.0F);
        alpha = Math.max(0.1F, Math.min(1.0F, alpha));
        float tx = Math.max(-18.0F, Math.min(18.0F, dx * 0.35F * sens));
        float ty = Math.max(-18.0F, Math.min(18.0F, -dy * 0.35F * sens));
        smoothDx += (tx - smoothDx) * alpha;
        smoothDy += (ty - smoothDy) * alpha;
        trailX[trailHead] = smoothDx;
        trailY[trailHead] = smoothDy;
        trailHead = (trailHead + 1) % TRAIL_CAPACITY;
        if (trailCount < TRAIL_CAPACITY) trailCount++;
    }

    public float smoothDx() { return smoothDx; }
    public float smoothDy() { return smoothDy; }
    public int trailCount() { return trailCount; }

    public float trailXAt(int ageIndex) {
        int idx = (trailHead - 1 - ageIndex + TRAIL_CAPACITY) % TRAIL_CAPACITY;
        return trailX[idx];
    }

    public float trailYAt(int ageIndex) {
        int idx = (trailHead - 1 - ageIndex + TRAIL_CAPACITY) % TRAIL_CAPACITY;
        return trailY[idx];
    }

    @Override
    protected void onDisable() {
        trailHead = 0;
        trailCount = 0;
        smoothDx = 0.0F;
        smoothDy = 0.0F;
    }
}
