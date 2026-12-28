package dev.aether.fabric.studio;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** FFmpeg input seeking and selectable MP4 tracks for single-recording timelines. */
final class TimelineMedia {
    private TimelineMedia() {}

    static boolean hasAudio(String ffmpeg, File source, int track) throws IOException, InterruptedException {
        // Use the installed encoder directly. Bundled distributions may omit ffprobe.
        Process probe = new ProcessBuilder(ffmpeg, "-nostdin", "-loglevel", "quiet",
                "-i", source.getAbsolutePath(), "-map", "0:a:" + track, "-frames:a", "1",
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

    static void appendTracks(StringBuilder filter, StringBuilder concat, int mask,
                             int index, float speed, long duration) {
        for (int track = 0; track < 3; track++) {
            if ((mask & (1 << track)) == 0) continue;
            String label = "[a" + index + "_" + track + "]";
            filter.append("[").append(index).append(":a:").append(track)
                    .append("]asetpts=PTS-STARTPTS,atempo=").append(speed)
                    .append(",apad,atrim=duration=").append(seconds(duration)).append(label).append(';');
            concat.append(label);
        }
    }

    static void finish(StringBuilder filter, StringBuilder concat, int clips, int mask) {
        filter.append(concat).append("concat=n=").append(clips).append(":v=1:a=")
                .append(Integer.bitCount(mask & 7)).append("[outv]");
        for (int track = 0; track < 3; track++) {
            if ((mask & (1 << track)) != 0) filter.append("[outa").append(track).append("]");
        }
    }

    private static String seconds(long millis) {
        return String.format(Locale.ROOT, "%.3f", millis / 1000.0);
    }
}
