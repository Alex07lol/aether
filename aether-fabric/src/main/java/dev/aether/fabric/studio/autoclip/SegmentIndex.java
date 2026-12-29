package dev.aether.fabric.studio.autoclip;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** FFmpeg publishes a row only after closing a segment. Keep two spare wrap slots. */
public final class SegmentIndex {
    public final File file;
    public final long startMs, endMs, mediaStartMs;
    private final long bytes;

    private SegmentIndex(File file, long start, long duration) {
        this.file = file;
        this.bytes = file.length();
        this.endMs = file.lastModified();
        this.startMs = endMs - duration;
        this.mediaStartMs = start;
    }

    boolean unchanged() {
        return bytes > 0 && bytes == file.length() && endMs == file.lastModified();
    }

    public static List<SegmentIndex> read(File dir) {
        List<SegmentIndex> result = new ArrayList<>();
        try {
            for (String row : Files.readAllLines(new File(dir, "list.csv").toPath(), StandardCharsets.UTF_8)) {
                String[] cols = row.split(",");
                if (cols.length != 3 || !cols[0].matches("seg_[0-9]+[.]ts")) continue;
                long start = Math.round(Double.parseDouble(cols[1]) * 1000);
                long end = Math.round(Double.parseDouble(cols[2]) * 1000);
                File file = new File(dir, cols[0]);
                if (end > start && file.length() > 0) result.add(new SegmentIndex(file, start, end - start));
            }
        } catch (IOException | NumberFormatException ignored) {
            // The first segment may still be open.
        }
        return result;
    }

    public static void appendOutput(List<String> cmd, int fps, int seconds, String recording) {
        int slots = (Math.max(15, Math.min(300, seconds)) + 1) / 2 + 1;
        cmd.add("-map"); cmd.add("0:v:0");
        cmd.add("-g"); cmd.add(Integer.toString(fps * 2));
        cmd.add("-force_key_frames"); cmd.add("expr:gte(t,n_forced*2)");
        cmd.add("-flags"); cmd.add("+global_header");
        cmd.add("-f"); cmd.add("tee");
        String segments = "[f=segment:segment_format=mpegts:segment_time=2:segment_wrap=" + (slots + 2)
            + ":segment_list=.buffer/list.csv:segment_list_size=" + slots
            + ":reset_timestamps=1:bsfs/v=h264_mp4toannexb";
        // Paths are relative to replaysDir so drive letters and user directory names never enter tee syntax.
        String prefix = recording == null ? "" : "[f=mp4:movflags=+faststart]" + recording + "|";
        cmd.add(prefix + segments + (recording == null ? "" : ":onfail=ignore") + "].buffer/seg_%03d.ts");
    }
}
