package dev.aether.fabric.performance;

/** Only scale under measured pressure. Keep low-resolution displays at native size. */
public final class WorldScale {
    private WorldScale() {}

    public static int percent(int level, int floor) {
        int min = Math.max(50, Math.min(95, floor));
        return Math.max(min, 100 - 10 * Math.max(0, Math.min(3, level)));
    }

    public static int safePercent(int width, int height, int requested) {
        if (width < 640 || height < 360) return 100;
        return Math.min(100, Math.max(requested,
                Math.max((64000 + width - 1) / width, (36000 + height - 1) / height)));
    }
}
