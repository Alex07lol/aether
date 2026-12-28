package dev.aether.fabric.studio.timeline;

public final class TimelineEditTest {
    public static void main(String[] args) {
        TimelineProject t = new TimelineProject("test");
        t.addClip(TimelineProject.TrackType.VIDEO, "test", 0, 0, 4000);
        if (!t.splitSource(2000) || !t.splitSource(3000)) throw new AssertionError("split");
        if (!t.editAt(500, 'I') || t.totalDurationMs() != 3500) throw new AssertionError("trim");
        if (!t.editAt(2700, 'O') || t.totalDurationMs() != 3200) throw new AssertionError("out");
        java.util.List<TimelineProject.Clip> frozen = t.frozenClips();
        if (!t.editAt(2100, 'V') || t.totalDurationMs() != 2850 || frozen.get(1).speed != 1F)
            throw new AssertionError("speed or export isolation");
        if (!t.undo() || t.totalDurationMs() != 3200 || !t.redo()) throw new AssertionError("undo");
        t.addMarker(3333);
        if (t.snapSource(3330, 5) != 3333 || t.editAt(2900, 'D')) throw new AssertionError("marker/gap");
    }
}
