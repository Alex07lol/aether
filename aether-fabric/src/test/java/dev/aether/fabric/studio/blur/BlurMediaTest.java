package dev.aether.fabric.studio.blur;

import dev.aether.fabric.studio.blur.BlurRuntimeManager.BlurJob;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.Files;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Optional integration test requiring FFmpeg and FFprobe on PATH. */
public final class BlurMediaTest {
    public static void main(String[] args) throws Exception {
        Path work = Files.createTempDirectory("aether blur media ");
        try {
            BufferedImage image = new BufferedImage(160, 90, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream jpg = new ByteArrayOutputStream();
            ImageIO.write(image, "jpg", jpg);
            Path preview = Files.createDirectories(work.resolve("blur/123")).resolve("blur_preview.jpg");
            Files.write(preview, jpg.toByteArray());
            if (BlurMedia.preview(work).getWidth() != 160) throw new AssertionError("preview");
            File video = work.resolve("legacy.aethervid").toFile();
            try (DataOutputStream out = new DataOutputStream(new FileOutputStream(video))) {
                out.writeInt(0x41455456);
                out.writeShort(1);
                for (int i = 0; i < 25; i++) {
                    out.writeLong(i * 40L);
                    out.writeInt(jpg.size());
                    jpg.writeTo(out);
                }
            }
            String cli = work.resolve("blur-cli").toString();
            BlurJob job = new BlurJob("test", video, "test", new BlurConfig());
            File converted = BlurMedia.convert(cli, job, work);
            BlurMedia.verify(cli, converted);
            if (converted.equals(video) || !video.isFile()) throw new AssertionError("source changed");
            Files.write(converted.toPath(), new byte[]{1, 2, 3});
            try {
                BlurMedia.verify(cli, converted);
                throw new AssertionError("invalid video accepted");
            } catch (IOException expected) {}
            try (RandomAccessFile data = new RandomAccessFile(video, "rw")) {
                data.setLength(data.length() - 1);
            }
            try {
                BlurMedia.convert(cli, job, work);
                throw new AssertionError("truncated legacy recording accepted");
            } catch (IOException expected) {}
        } finally {
            BlurMedia.cleanup(work);
        }
        if (Files.exists(work)) throw new AssertionError("temporary files left behind");
        System.out.println("BlurMediaTest passed");
    }
}
