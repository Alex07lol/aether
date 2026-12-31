package dev.aether.fabric.performance;

/** Limits extra rebuilds sent to the existing dispatcher during a single frame. */
public final class ChunkWorkPolicy {
    private int remaining;

    public void begin(int limit) {
        remaining = Math.max(0, Math.min(8, limit));
    }

    public boolean available() { return remaining > 0; }

    public boolean offer(double x, double y, double z, int minX, int minY, int minZ) {
        if (remaining <= 0) return false;
        double dx = Math.max(0, Math.abs(x - minX - 8) - 8);
        double dy = Math.max(0, Math.abs(y - minY - 8) - 8);
        double dz = Math.max(0, Math.abs(z - minZ - 8) - 8);
        // Keep the nearest sections synchronous for mining and block placement.
        if (dx * dx + dy * dy + dz * dz <= 100) return false;
        remaining--;
        return true;
    }
}
