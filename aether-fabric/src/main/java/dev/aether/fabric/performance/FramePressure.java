package dev.aether.fabric.performance;

/** Half-second windows, fast response to sustained misses and slower recovery. */
public final class FramePressure {
    private long previous, elapsed;
    private int frames, misses, good, tier;
    private double mean;
    public void reset() {
        previous = elapsed = 0;
        frames = misses = good = tier = 0;
        mean = 0;
    }
    public int level() { return tier; }
    public double meanMs() { return mean; }
    public void frame(long now, int target) {
        long delta = now - previous;
        boolean first = previous == 0;
        previous = now;
        if (first || delta <= 0 || delta > 250_000_000L) {
            frames = 0;
            elapsed = 0;
            good = misses = 0;
            return;
        }
        elapsed += delta;
        frames++;
        if (elapsed < 500_000_000L) return;
        mean = elapsed / (frames * 1_000_000.0);
        double ratio = mean * target / 1000.0;
        misses = ratio > 1.12 ? misses + 1 : 0;
        good = ratio <= 1.03 ? good + 1 : 0;
        if (misses >= 2) { tier = Math.min(3, tier + 1); misses = 0; }
        if (good >= 6) { tier = Math.max(0, tier - 1); good = 0; }
        frames = 0;
        elapsed = 0;
    }
}
