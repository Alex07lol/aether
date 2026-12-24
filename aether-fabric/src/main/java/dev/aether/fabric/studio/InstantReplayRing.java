package dev.aether.fabric.studio;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Rolling segmented instant-replay buffer (15s..300s) with segment pinning during clip saves.
 */
public final class InstantReplayRing {

    public static final class Segment {
        public final int id;
        public final long startMs;
        public final long endMs;
        public final long bytes;
        private int pinCount;

        public Segment(int id, long startMs, long endMs, long bytes) {
            this.id = id;
            this.startMs = startMs;
            this.endMs = endMs;
            this.bytes = Math.max(0L, bytes);
        }

        public boolean isPinned() { return pinCount > 0; }
    }

    private final long windowMs;
    private final long maxDiskBytes;
    private final List<Segment> segments = new ArrayList<Segment>();
    private long totalBytes;

    public InstantReplayRing(int durationSeconds, long maxDiskBytes) {
        int clampedSec = Math.max(15, Math.min(300, durationSeconds));
        this.windowMs = clampedSec * 1000L;
        this.maxDiskBytes = Math.max(1024L * 1024L, maxDiskBytes);
    }

    public synchronized void addSegment(Segment seg, long nowMs) {
        if (seg == null) return;
        segments.add(seg);
        totalBytes += seg.bytes;
        expireOld(nowMs);
    }

    public synchronized List<Segment> pinClip(long nowMs) {
        long cutoff = nowMs - windowMs;
        List<Segment> pinned = new ArrayList<Segment>();
        for (Segment s : segments) {
            if (s.endMs >= cutoff) {
                s.pinCount++;
                pinned.add(s);
            }
        }
        return pinned;
    }

    public synchronized void unpin(List<Segment> pinned, long nowMs) {
        if (pinned != null) {
            for (Segment s : pinned) {
                if (s.pinCount > 0) s.pinCount--;
            }
        }
        expireOld(nowMs);
    }

    public synchronized int expireOld(long nowMs) {
        int removed = 0;
        long cutoff = nowMs - windowMs;
        Iterator<Segment> it = segments.iterator();
        while (it.hasNext()) {
            Segment s = it.next();
            if (s.isPinned()) continue;
            if (s.endMs < cutoff || totalBytes > maxDiskBytes) {
                it.remove();
                totalBytes -= s.bytes;
                removed++;
            }
        }
        return removed;
    }

    public synchronized int segmentCount() { return segments.size(); }
    public synchronized long totalBytes() { return totalBytes; }
}
