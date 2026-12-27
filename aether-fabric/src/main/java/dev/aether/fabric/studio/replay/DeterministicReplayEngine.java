package dev.aether.fabric.studio.replay;

import dev.aether.fabric.studio.storage.CinematicContainer;
import dev.aether.fabric.studio.storage.CinematicContainer.Checkpoint;
import dev.aether.fabric.studio.storage.CinematicContainer.LoadedReplay;

import java.util.List;

/**
 * Isolated deterministic replay clock and checkpoint-accelerated seeker.
 * Never sends packets to live servers or mutates live player state.
 */
public final class DeterministicReplayEngine {

    private static final DeterministicReplayEngine INSTANCE = new DeterministicReplayEngine();

    private boolean activeSession;
    private boolean playing;
    private double speed = 1.0D;
    private long clockMs;
    private long durationMs;
    private LoadedReplay loaded;
    private int eventCursor;
    private final CastProfile castProfile = new CastProfile();

    private DeterministicReplayEngine() {}

    public static DeterministicReplayEngine instance() {
        return INSTANCE;
    }

    public synchronized void openSession(LoadedReplay replay) {
        this.loaded = replay;
        this.activeSession = replay != null;
        this.playing = false;
        this.clockMs = 0L;
        this.eventCursor = 0;
        this.durationMs = (replay != null && !replay.events.isEmpty())
            ? Math.max(1L, replay.events.get(replay.events.size() - 1).timeMs)
            : 0L;
    }

    public synchronized void closeSession() {
        this.activeSession = false;
        this.playing = false;
        this.loaded = null;
        this.eventCursor = 0;
        this.clockMs = 0L;
        this.durationMs = 0L;
    }

    public synchronized void advanceDeltaMs(long realDeltaMs) {
        if (!activeSession || !playing || realDeltaMs <= 0L) return;
        seekToMs(clockMs + Math.round(realDeltaMs * speed));
        if (clockMs >= durationMs) {
            playing = false;
        }
    }

    public synchronized void stepTick(int ticks) {
        seekToMs(clockMs + ticks * 50L);
    }

    public synchronized void stepFrame(int frames, int fps) {
        long stepMs = Math.max(1L, Math.round(1000.0D / Math.max(1, fps)));
        seekToMs(clockMs + frames * stepMs);
    }

    /** Seeks forward or backward using periodic checkpoints to avoid linear replay scans. */
    public synchronized int seekToMs(long targetMs) {
        this.clockMs = Math.max(0L, Math.min(durationMs, targetMs));
        if (loaded == null || loaded.events.isEmpty()) {
            eventCursor = 0;
            return 0;
        }
        List<Checkpoint> cps = loaded.checkpoints;
        int startIdx = 0;
        if (!cps.isEmpty()) {
            int lo = 0, hi = cps.size() - 1;
            while (lo < hi) {
                int mid = (lo + hi + 1) >>> 1;
                if (cps.get(mid).timeMs <= this.clockMs) lo = mid;
                else hi = mid - 1;
            }
            if (cps.get(lo).timeMs <= this.clockMs) {
                startIdx = cps.get(lo).eventIndex;
            }
        }
        int idx = startIdx;
        List<CinematicContainer.Event> evs = loaded.events;
        while (idx < evs.size() && evs.get(idx).timeMs <= this.clockMs) {
            idx++;
        }
        this.eventCursor = idx;
        return idx;
    }

    public synchronized boolean isReplaySessionActive() { return activeSession; }
    public synchronized boolean isPlaying() { return playing; }
    public synchronized void setPlaying(boolean p) { this.playing = p; }
    public synchronized double speed() { return speed; }
    public synchronized void setSpeed(double s) { this.speed = Math.max(0.1D, Math.min(8.0D, s)); }
    public synchronized long clockMs() { return clockMs; }
    public synchronized long durationMs() { return durationMs; }
    public synchronized int eventCursor() { return eventCursor; }
    public CastProfile castProfile() { return castProfile; }
}
