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
            String audio = TimelineMedia.audio(2, 0.5F, 3000);
            if (!audio.equals("[2:a:0]asetpts=PTS-STARTPTS,atempo=0.5,apad,atrim=duration=3.000[a2];"))
                throw new AssertionError(audio);
        } finally {
            Locale.setDefault(previous);
        }
    }
}
