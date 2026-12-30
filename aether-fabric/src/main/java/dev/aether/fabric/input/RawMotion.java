package dev.aether.fabric.input;

/** One JInput session. Publish both axes together and keep sub-counts across frames. */
final class RawMotion {
    private static final long TIMEOUT_NS = 100_000_000L;
    private double x, y;
    private long lastReport;
    private boolean ready, handoff;
    // Only read by the client thread after drain succeeds.
    int dx, dy;

    synchronized void begin(long now) {
        reset();
        lastReport = now;
        ready = handoff = true;
    }

    synchronized void report(float right, float down, long now) {
        if (!Float.isFinite(right) || !Float.isFinite(down)) {
            reset();
            return;
        }
        if (!ready || now - lastReport >= TIMEOUT_NS) {
            begin(now);
            return;
        }
        x += right;
        y -= down; // Minecraft's positive Y is up.
        lastReport = now;
    }

    synchronized boolean drain(long now) {
        if (!ready) return false;
        if (now - lastReport >= TIMEOUT_NS) {
            reset();
            return false;
        }
        if (handoff) {
            // LWJGL already collected this interval, including the discovery poll.
            handoff = false;
            x = y = 0;
            return false;
        }
        // Round the accumulated position once. Subtracting the emitted integers keeps
        // the result independent of how reports are grouped, even during reversals.
        dx = (int) Math.round(x);
        dy = (int) Math.round(y);
        x -= dx;
        y -= dy;
        return true;
    }

    synchronized void reset() {
        ready = false;
        x = y = 0;
    }
}
