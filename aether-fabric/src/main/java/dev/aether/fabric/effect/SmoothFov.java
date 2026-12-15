package dev.aether.fabric.effect;

/**
 * Eases the field of view toward a target value over time.
 * <p>
 * Used by the Zoom module hook in {@code EntityRendererMixin}. The value moves toward the
 * target by an exponential curve, so a change never snaps. The time constant is the ease time
 * setting in milliseconds: about 63 % of the gap closes in that time.
 */
public final class SmoothFov {

    private static float current;
    private static long lastNanos;
    private static boolean ready;

    private SmoothFov() {
    }

    /** Sets the value at once, with no easing. */
    public static void snap(float value) {
        current = value;
        lastNanos = System.nanoTime();
        ready = true;
    }

    /**
     * Moves the value toward {@code target} and returns it.
     *
     * @param target the value to reach
     * @param timeMs the ease time in milliseconds; 0 or less snaps at once
     */
    public static float ease(float target, int timeMs) {
        long now = System.nanoTime();
        if (!ready || timeMs <= 0) {
            current = target;
            lastNanos = now;
            ready = true;
            return current;
        }
        float dt = (now - lastNanos) / 1.0E9F;
        lastNanos = now;
        float alpha = (float) (1.0D - Math.exp(-dt / (timeMs / 1000.0F)));
        current += (target - current) * alpha;
        return current;
    }
}
