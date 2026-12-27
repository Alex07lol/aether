package dev.aether.fabric.studio.capture;

/**
 * Monotonic deadline-based frame pacer for fixed-FPS video output.
 * Computes exact frame emission counts (duplicating when game FPS dips) so a 10s
 * recording retains 10s of playback duration without drifting or speeding up.
 */
public final class FramePacer {

    private final long frameIntervalNs;
    private long startNs;
    private long emittedFrames;
    private long droppedFrames;

    public FramePacer(int targetFps) {
        int fps = Math.max(1, Math.min(240, targetFps));
        this.frameIntervalNs = 1_000_000_000L / fps;
    }

    public void reset(long nowNs) {
        this.startNs = nowNs;
        this.emittedFrames = 0L;
        this.droppedFrames = 0L;
    }

    /**
     * Returns how many frames should be emitted for {@code nowNs} (0 if ahead of schedule,
     * 1 on normal pacing, >1 if gameplay FPS dipped below target FPS).
     */
    public int framesDue(long nowNs) {
        if (startNs == 0L) {
            startNs = nowNs;
            emittedFrames = 1L;
            return 1;
        }
        long elapsedNs = Math.max(0L, nowNs - startNs);
        long targetIndex = (elapsedNs / frameIntervalNs) + 1L;
        if (targetIndex <= emittedFrames) {
            return 0;
        }
        long due = Math.min(8L, targetIndex - emittedFrames);
        emittedFrames += due;
        return (int) due;
    }

    public void recordDrop() {
        droppedFrames++;
    }

    public long emittedFrames() { return emittedFrames; }
    public long droppedFrames() { return droppedFrames; }
}
