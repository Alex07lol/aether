package dev.aether.fabric.studio.timeline;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Non-destructive multitrack Studio timeline supporting video, camera, and audio tracks,
 * clip trimming, splitting at playhead, ripple deletion, snapping, and undo/redo.
 */
public final class TimelineProject {

    public enum TrackType { VIDEO, CAMERA, AUDIO }
    public enum Transition { NONE, FADE_IN, FADE_OUT, CROSSFADE }

    public static final class Clip {
        public final String id;
        public final TrackType track;
        public final String sourcePath;
        public long startMs;
        public long inMs;
        public long outMs;
        public float speed = 1.0F;
        public Transition transition = Transition.NONE;

        public Clip(String id, TrackType track, String sourcePath, long startMs, long inMs, long outMs) {
            this.id = id;
            this.track = track;
            this.sourcePath = sourcePath;
            this.startMs = Math.max(0L, startMs);
            this.inMs = Math.max(0L, inMs);
            this.outMs = Math.max(this.inMs + 100L, outMs);
        }

        public long durationMs() {
            return Math.max(50L, Math.round((outMs - inMs) / Math.max(0.1F, speed)));
        }

        public long endMs() {
            return startMs + durationMs();
        }

        public Clip copy(String newId) {
            Clip c = new Clip(newId, track, sourcePath, startMs, inMs, outMs);
            c.speed = speed;
            c.transition = transition;
            return c;
        }
    }

    private final String name;
    private final List<Clip> clips = new ArrayList<Clip>();
    private final List<Long> markers = new ArrayList<Long>();
    private final Deque<List<Clip>> undoStack = new ArrayDeque<List<Clip>>();
    private final Deque<List<Clip>> redoStack = new ArrayDeque<List<Clip>>();
    private int idSeq;
    private boolean snapEnabled = true;

    public TimelineProject(String name) {
        this.name = name == null ? "Untitled Project" : name;
    }

    /** A recording opened from disk is the baseline for undo. */
    public void clearHistory() {
        undoStack.clear();
        redoStack.clear();
    }

    Clip appendSavedClip(String source, long start, long from, long to, float speed) {
        Clip c = new Clip("clip-" + (++idSeq), TrackType.VIDEO, source, start, from, to);
        c.speed = speed;
        clips.add(c);
        return c;
    }

    public Clip addClip(TrackType track, String sourcePath, long startMs, long inMs, long outMs) {
        pushUndo();
        Clip c = new Clip("clip-" + (++idSeq), track, sourcePath, startMs, inMs, outMs);
        clips.add(c);
        sortClips();
        return c;
    }

    /** The preview uses the source clock. Export uses contiguous edited time. */
    public Clip atSource(long ms) {
        for (Clip c : clips) {
            if (c.track == TrackType.VIDEO && ms >= c.inMs && ms < c.outMs) return c;
        }
        return null;
    }

    public boolean splitSource(long ms) {
        Clip c = atSource(ms);
        if (c == null || ms - c.inMs < 100 || c.outMs - ms < 100) return false;
        return splitAt(c.id, c.startMs + Math.round((ms - c.inMs) / (double) c.speed));
    }

    public boolean editAt(long ms, char operation) {
        Clip c = atSource(ms);
        if (c == null) return false;
        if (operation == 'D') return clips.size() > 1 && rippleDelete(c.id);
        if (operation == 'I' && (ms == c.inMs || c.outMs - ms < 100)) return false;
        if (operation == 'O' && ms - c.inMs < 100) return false;
        if ("IOV".indexOf(operation) < 0) return false;
        pushUndo();
        long end = c.endMs();
        if (operation == 'I') c.inMs = ms;
        if (operation == 'O') c.outMs = ms;
        if (operation == 'V') c.speed = c.speed >= 2F ? 0.5F : c.speed * 2F;
        long shift = c.endMs() - end;
        for (Clip next : clips) {
            if (next != c && next.track == c.track && next.startMs >= end) next.startMs += shift;
        }
        return true;
    }

    public long snapSource(long candidate, long threshold) {
        if (!snapEnabled) return candidate;
        long best = candidate, distance = threshold + 1;
        for (long marker : markers) {
            if (Math.abs(marker - candidate) < distance) {
                best = marker;
                distance = Math.abs(marker - candidate);
            }
        }
        for (Clip c : clips) {
            if (Math.abs(c.inMs - candidate) < distance) {
                best = c.inMs;
                distance = Math.abs(c.inMs - candidate);
            }
            if (Math.abs(c.outMs - candidate) < distance) {
                best = c.outMs;
                distance = Math.abs(c.outMs - candidate);
            }
        }
        return best;
    }

    public List<Clip> frozenClips() { return snapshot(); }

    public boolean splitAt(String clipId, long playheadMs) {
        Clip target = find(clipId);
        if (target == null || playheadMs <= target.startMs + 50L || playheadMs >= target.endMs() - 50L) {
            return false;
        }
        long splitSourceOffset = Math.round((playheadMs - target.startMs) * target.speed);
        long splitSourceMs = target.inMs + splitSourceOffset;
        if (splitSourceMs - target.inMs < 100 || target.outMs - splitSourceMs < 100) return false;
        pushUndo();
        long origOut = target.outMs;
        target.outMs = splitSourceMs;
        Clip right = new Clip("clip-" + (++idSeq), target.track, target.sourcePath, playheadMs, splitSourceMs, origOut);
        right.speed = target.speed;
        clips.add(right);
        sortClips();
        return true;
    }

    public boolean rippleDelete(String clipId) {
        Clip target = find(clipId);
        if (target == null) return false;
        pushUndo();
        long delta = target.durationMs();
        long removedEnd = target.endMs();
        TrackType tr = target.track;
        clips.remove(target);
        for (Clip c : clips) {
            if (c.track == tr && c.startMs >= removedEnd) {
                c.startMs = Math.max(0L, c.startMs - delta);
            }
        }
        return true;
    }

    public void beginEditTransaction() {
        pushUndo();
    }

    public boolean trimClip(String clipId, boolean leftEdge, long newSourceMs, long sourceDurationMs) {
        Clip target = find(clipId);
        if (target == null) return false;
        if (leftEdge) {
            long clamped = Math.max(0L, Math.min(target.outMs - 100L, newSourceMs));
            if (clamped == target.inMs) return false;
            target.inMs = clamped;
        } else {
            long maxOut = Math.max(target.inMs + 100L, sourceDurationMs);
            long clamped = Math.max(target.inMs + 100L, Math.min(maxOut, newSourceMs));
            if (clamped == target.outMs) return false;
            target.outMs = clamped;
        }
        return true;
    }

    public Clip duplicateClip(String clipId) {
        Clip target = find(clipId);
        if (target == null) return null;
        pushUndo();
        Clip copy = target.copy("clip-" + (++idSeq));
        copy.startMs = target.endMs();
        clips.add(copy);
        sortClips();
        return copy;
    }

    public long snapPosition(long candidateMs, long thresholdMs) {
        if (!snapEnabled) return Math.max(0L, candidateMs);
        long best = candidateMs;
        long bestDist = thresholdMs + 1L;
        for (Clip c : clips) {
            long d1 = Math.abs(c.startMs - candidateMs);
            if (d1 < bestDist) { bestDist = d1; best = c.startMs; }
            long d2 = Math.abs(c.endMs() - candidateMs);
            if (d2 < bestDist) { bestDist = d2; best = c.endMs(); }
        }
        for (Long m : markers) {
            long d = Math.abs(m - candidateMs);
            if (d < bestDist) { bestDist = d; best = m; }
        }
        return Math.max(0L, best);
    }

    public void addMarker(long timeMs) {
        if (!markers.contains(timeMs)) {
            markers.add(timeMs);
            Collections.sort(markers);
        }
    }

    public boolean undo() {
        if (undoStack.isEmpty()) return false;
        redoStack.push(snapshot());
        clips.clear();
        clips.addAll(undoStack.pop());
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) return false;
        undoStack.push(snapshot());
        clips.clear();
        clips.addAll(redoStack.pop());
        return true;
    }

    public long totalDurationMs() {
        long max = 0L;
        for (Clip c : clips) {
            if (c.endMs() > max) max = c.endMs();
        }
        return max;
    }

    private final List<Clip> readOnlyClips = Collections.unmodifiableList(clips);
    public List<Clip> clips() { return readOnlyClips; }
    public List<Long> markers() { return Collections.unmodifiableList(markers); }
    public String name() { return name; }
    public boolean isSnapEnabled() { return snapEnabled; }
    public void setSnapEnabled(boolean s) { this.snapEnabled = s; }

    private Clip find(String id) {
        for (Clip c : clips) {
            if (c.id.equals(id)) return c;
        }
        return null;
    }

    private void sortClips() {
        Collections.sort(clips, Comparator.comparingLong(c -> c.startMs));
    }

    private void pushUndo() {
        undoStack.push(snapshot());
        while (undoStack.size() > 64) undoStack.removeLast();
        redoStack.clear();
    }

    private List<Clip> snapshot() {
        List<Clip> copy = new ArrayList<Clip>(clips.size());
        for (Clip c : clips) copy.add(c.copy(c.id));
        return copy;
    }
}
