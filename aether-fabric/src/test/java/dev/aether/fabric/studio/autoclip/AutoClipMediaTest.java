package dev.aether.fabric.studio.autoclip;

import dev.aether.fabric.studio.ReplaySession;
import dev.aether.fabric.studio.autoclip.HighlightVerifier.HighlightKind;
import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Optional integration test. Requires FFmpeg with libx264 and ffprobe on PATH. */
public final class AutoClipMediaTest {
    public static void main(String[] args) throws Exception {
        File game = Files.createTempDirectory("aether clip test").toFile();
        try {
            File dir = ReplaySession.replaysDir(game);
            File source = new File(dir, ".buffer");
            if (!source.mkdirs()) throw new AssertionError("buffer");
            List<String> cmd = new ArrayList<>(Arrays.asList("ffmpeg", "-v", "error", "-y", "-f", "lavfi",
                "-i", "testsrc2=size=160x90:rate=10", "-t", "32", "-c:v", "libx264", "-preset", "ultrafast"));
            SegmentIndex.appendOutput(cmd, 10, 15, "session.mp4");
            run(new ProcessBuilder(cmd).directory(dir));
            List<SegmentIndex> index = SegmentIndex.read(source);
            if (index.size() != 9 || index.get(0).mediaStartMs != 14000L) throw new AssertionError("wrap");
            // Synthetic video encodes faster than real time. Simulate actual segment close times.
            long now = System.currentTimeMillis();
            for (SegmentIndex seg : index) {
                if (!seg.file.setLastModified(now - 32000L + seg.mediaStartMs + 2000L)) throw new AssertionError();
            }
            PendingHighlightManager mgr = PendingHighlightManager.instance();
            AutoClipConfig cfg = new AutoClipConfig();
            cfg.enabled = true;
            cfg.postEventSec = 2;
            mgr.offerHighlight(game, source, HighlightKind.NORMAL_KILL, "Steve", 4,
                now - 10000L, now - 2000L, "test", cfg, now);
            CountDownLatch done = new CountDownLatch(1);
            PendingHighlightManager.HighlightEntry entry = mgr.acceptActive(game, source, cfg, now, file -> done.countDown());
            mgr.segmentBuffer().finishSession(source);
            if (!done.await(10, TimeUnit.SECONDS)) throw new AssertionError(entry.processingStatus);
            for (File video : Arrays.asList(new File(dir, "session.mp4"), entry.savedFile)) {
                run(new ProcessBuilder("ffmpeg", "-xerror", "-v", "error", "-i", video.getPath(), "-f", "null", "-"));
                Process probe = new ProcessBuilder("ffprobe", "-v", "error", "-show_entries", "format=duration",
                    "-of", "csv=p=0", video.getPath()).start();
                String duration = new java.io.BufferedReader(new java.io.InputStreamReader(probe.getInputStream())).readLine();
                if (probe.waitFor() != 0 || Math.abs(Double.parseDouble(duration) - (video == entry.savedFile ? 10 : 32)) > 0.25)
                    throw new AssertionError("Unexpected duration " + duration);
            }
            mgr.segmentBuffer().awaitIdle();
            if (mgr.segmentBuffer().retainedBytes() != 0) throw new AssertionError("leak");
            System.out.println("AutoClipMediaTest passed");
        } finally {
            try (java.util.stream.Stream<java.nio.file.Path> paths = Files.walk(game.toPath())) {
                paths.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
            }
        }
    }

    private static void run(ProcessBuilder cmd) throws Exception {
        Process process = cmd.inheritIO().start();
        if (!process.waitFor(15, TimeUnit.SECONDS)) process.destroyForcibly();
        if (process.isAlive() || process.exitValue() != 0) throw new AssertionError(cmd.command());
    }
}
