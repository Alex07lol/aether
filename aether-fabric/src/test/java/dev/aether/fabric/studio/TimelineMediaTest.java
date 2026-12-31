package dev.aether.fabric.studio;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class TimelineMediaTest {
    public static void main(String[] args) {
        Locale previous = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            List<String> cmd = new ArrayList<>();
            File source = new File("Recording 1.mp4");
            TimelineMedia.input(cmd, source, 1200250, 1201750);
            if (!cmd.equals(Arrays.asList("-ss", "1200.250", "-t", "1.500", "-i", source.getAbsolutePath())))
                throw new AssertionError(cmd);
            if (!TimelineMedia.blend(1).isEmpty() || !TimelineMedia.blend(2).equals(",tmix=frames=2:weights='0.50000000 0.50000000'")
                    || !TimelineMedia.blend(64).startsWith(",tmix=frames=4:")) throw new AssertionError("temporal weights");
            for (int mask = 0; mask < 8; mask++) {
                StringBuilder filter = new StringBuilder(), concat = new StringBuilder();
                for (int i = 0; i < 2; i++) {
                    concat.append("[v").append(i).append("]");
                    TimelineMedia.appendTracks(filter, concat, mask, i, .5F, 3000);
                }
                TimelineMedia.finish(filter, concat, 2, mask);
                String graph = filter.toString();
                if (!graph.contains("concat=n=2:v=1:a=" + Integer.bitCount(mask) + "[outv]"))
                    throw new AssertionError(graph);
                for (int track = 0; track < 3; track++) {
                    boolean selected = (mask & (1 << track)) != 0;
                    if (graph.contains("[1:a:" + track + "]asetpts=PTS-STARTPTS,atempo=0.5,apad,atrim=duration=3.000") != selected
                            || graph.contains("[outa" + track + "]") != selected)
                        throw new AssertionError(graph);
                }
                if (mask == 5 && !graph.endsWith("[v0][a0_0][a0_2][v1][a1_0][a1_2]concat=n=2:v=1:a=2[outv][outa0][outa2]"))
                    throw new AssertionError("sparse track order");
            }
        } finally {
            Locale.setDefault(previous);
        }
    }
}
