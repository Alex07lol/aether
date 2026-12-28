package dev.aether.fabric.studio;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** FFmpeg input seeking and first-track audio for single-recording timelines. */
final class TimelineMedia {
    private TimelineMedia() {}

    static boolean hasAudio(String ffmpeg, File source) throws IOException, InterruptedException {
        // Use the installed encoder directly. Bundled distributions may omit ffprobe.
        Process probe = new ProcessBuilder(ffmpeg, "-nostdin", "-loglevel", "quiet",
                "-i", source.getAbsolutePath(), "-map", "0:a:0", "-frames:a", "1",
                "-c:a", "copy", "-f", "null", "-").start();
        try {
            if (!probe.waitFor(8, TimeUnit.SECONDS)) throw new IOException("Audio probe timed out");
            return probe.exitValue() == 0;
        } finally {
            if (probe.isAlive()) probe.destroyForcibly();
        }
    }

    static void input(List<String> cmd, File source, long from, long to) {
        // Seek at the demuxer instead of decoding the prefix again for every split.
        cmd.add("-ss"); cmd.add(seconds(from));
        cmd.add("-t"); cmd.add(seconds(to - from));
        cmd.add("-i"); cmd.add(source.getAbsolutePath());
    }

    static String audio(int index, float speed, long duration) {
        return "[" + index + ":a:0]asetpts=PTS-STARTPTS,atempo=" + speed
                + ",apad,atrim=duration=" + seconds(duration) + "[a" + index + "];";
    }

    private static String seconds(long millis) {
        return String.format(Locale.ROOT, "%.3f", millis / 1000.0);
    }
}
