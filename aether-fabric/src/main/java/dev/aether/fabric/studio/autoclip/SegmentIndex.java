package dev.aether.fabric.studio.autoclip;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** FFmpeg publishes a row only after closing a segment. Keep two spare wrap slots. */
public final class SegmentIndex {
    private static final java.util.regex.Pattern SEGMENT = java.util.regex.Pattern.compile("seg_[0-9]+[.]ts");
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
                if (cols.length != 3 || !SEGMENT.matcher(cols[0]).matches()) continue;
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

    public static final int MAX_SECONDS = 300;

    public static void trim(File dir, int seconds) {
        List<SegmentIndex> closed = read(dir);
        int keep = slots(seconds);
        for (int i = 0; i < closed.size() - keep; i++) {
            SegmentIndex segment = closed.get(i);
            if (segment.unchanged()) segment.file.delete();
        }
    }

    private static int slots(int seconds) {
        return (Math.max(15, Math.min(MAX_SECONDS, seconds)) + 1) / 2 + 1;
    }

    public static void appendOutput(List<String> cmd, int fps, int seconds, String recording) {
        int slots = slots(seconds);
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
