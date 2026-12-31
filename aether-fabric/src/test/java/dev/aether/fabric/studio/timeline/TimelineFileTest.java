package dev.aether.fabric.studio.timeline;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

public final class TimelineFileTest {
    public static void main(String[] args) throws Exception {
        File source = File.createTempFile("studio-test", ".replay");
        File edits = TimelineFile.sidecar(source);
        try {
            TimelineProject t = new TimelineProject("demo");
            t.addClip(TimelineProject.TrackType.VIDEO, source.getAbsolutePath(), 0, 0, 4000);
            t.clearHistory();
            if (t.undo()) throw new AssertionError("empty undo");
            t.splitSource(2000);
            t.editAt(500, 'I');
            t.editAt(2500, 'V');
            t.addMarker(1500);
            t.setSnapEnabled(false);
            TimelineFile.save(source, t);
            TimelineFile.save(source, t);
            TimelineProject restored = TimelineFile.load(source, 4000);
            if (restored.totalDurationMs() != 2500 || restored.clips().get(1).startMs != 1500
                    || restored.isSnapEnabled() || restored.markers().get(0) != 1500L || restored.undo()
                    || source.length() != 0) throw new AssertionError("roundtrip");
            Files.write(source.toPath(), new byte[]{1});
            try {
                TimelineFile.load(source, 4000);
                throw new AssertionError("stale recording");
            } catch (IOException expected) {}
            Files.write(edits.toPath(), new byte[]{0});
            try {
                TimelineFile.load(source, 4000);
                throw new AssertionError("truncated edits");
            } catch (IOException expected) {}
        } finally {
            Files.deleteIfExists(edits.toPath());
            Files.deleteIfExists(source.toPath());
        }
    }
}
