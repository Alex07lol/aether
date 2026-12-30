package dev.aether.fabric.studio;

import dev.aether.fabric.studio.autoclip.SegmentIndex;
import java.io.File;
import java.nio.file.Files;
import java.util.Collections;

public final class CaptureWindowTest {
    public static void main(String[] args) throws Exception {
        String masked = NameMask.apply("§aAl§bex§r killed Alex_1", Collections.singleton("Alex"));
        if (!masked.equals("§a**§b**§r killed Alex_1")) throw new AssertionError(masked);
        File dir = Files.createTempDirectory("window").toFile();
        try {
            StringBuilder csv = new StringBuilder();
            for (int i = 0; i < 20; i++) {
                String file = "seg_" + i + ".ts";
                Files.write(new File(dir, file).toPath(), new byte[]{1});
                csv.append(file).append(',').append(i * 2).append(',').append(i * 2 + 2).append('\n');
                Files.write(new File(dir, "list.csv").toPath(), csv.toString().getBytes("UTF-8"));
                SegmentIndex.trim(dir, i < 12 ? 15 : 30);
                if (i == 11 && SegmentIndex.read(dir).size() != 9) throw new AssertionError("shrink");
            }
            if (SegmentIndex.read(dir).size() != 16) throw new AssertionError("growth");
        } finally {
            for (File f : dir.listFiles()) Files.delete(f.toPath());
            Files.delete(dir.toPath());
        }
        System.out.println("CaptureWindowTest passed");
    }
}
