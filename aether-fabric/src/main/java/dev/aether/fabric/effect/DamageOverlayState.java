package dev.aether.fabric.effect;

/** Tracks locally observed player damage timestamps for {@code DamageOverlayModule}. */
public final class DamageOverlayState {

    private static volatile long lastDamageMs;

    private DamageOverlayState() {}

    public static void trigger() {
        lastDamageMs = System.currentTimeMillis();
    }

    /** Returns normalized fade factor in [0, 1] for the given fade duration. */
    public static float fadeFactor(int durationMs) {
        long t = lastDamageMs;
        if (t <= 0L) return 0.0F;
        long elapsed = System.currentTimeMillis() - t;
        if (elapsed < 0L || elapsed >= durationMs) return 0.0F;
        float progress = (float) elapsed / Math.max(1, durationMs);
        // Smooth ease-out curve
        float inv = 1.0F - progress;
        return inv * inv;
    }
}
