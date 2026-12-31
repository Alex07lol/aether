package dev.aether.fabric.studio.blur;

import dev.aether.fabric.studio.blur.BlurRuntimeManager.BlurJob;
import dev.aether.fabric.studio.blur.BlurRuntimeManager.JobStatus;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageReadParam;
import javax.imageio.stream.ImageInputStream;

/** Worker-only operations for the external Blur CLI. */
final class BlurMedia {
    private BlurMedia() {}
    private static final boolean WINDOWS = File.separatorChar == '\\';

    static String tool(String cli, String name) {
        File root = new File(cli).getParentFile();
        if (WINDOWS && new File(root, "lib/vapoursynth/vspipe.exe").isFile()
                && new File(root, "lib/ffmpeg/ffmpeg.exe").isFile()) {
            return new File(root, "lib/" + (name.equals("vspipe") ? "vapoursynth" : "ffmpeg")
                    + "/" + name + ".exe").getAbsolutePath();
        }
        return name;
    }

    // Redirect to a file so a blocked read cannot defeat the timeout.
    private static String query(String... args) throws IOException, InterruptedException {
        Path log = Files.createTempFile("aether-probe-", ".txt");
        Process proc = null;
        try {
            proc = new ProcessBuilder(args).redirectErrorStream(true).redirectOutput(log.toFile()).start();
            if (!proc.waitFor(5, TimeUnit.SECONDS)) throw new IOException(args[0] + " timed out");
            if (proc.exitValue() != 0 || Files.size(log) > 262144) throw new IOException(args[0] + " probe failed");
            return new String(Files.readAllBytes(log), StandardCharsets.UTF_8);
        } finally {
            if (proc != null && proc.isAlive()) proc.destroyForcibly().waitFor(2, TimeUnit.SECONDS);
            log.toFile().delete();
        }
    }

    static String probe(String cli) throws IOException, InterruptedException {
        String help = query(cli, "--help");
        for (String flag : new String[]{"--input", "--output", "--config-path", "--preview", "--verbose"}) {
            if (!help.contains(flag)) throw new IOException("Incompatible blur-cli (missing " + flag + ")");
        }
        for (String name : new String[]{"ffmpeg", "ffprobe", "vspipe"}) {
            try {
                String info = query(tool(cli, name), name.equals("vspipe") ? "--version" : "-version");
                if (!info.toLowerCase(Locale.ROOT).contains(name.equals("vspipe") ? "vapoursynth" : name))
                    throw new IOException("Unexpected version output");
            } catch (IOException e) {
                throw new IOException(name + " unavailable or incompatible", e);
            }
        }
        // Upstream has no --version. Only a successful render verifies the chosen plugins.
        return "CLI and tools detected";
    }

    static void checkModel(String cli, BlurConfig cfg) throws IOException {
        // Upstream resolves the model unconditionally while building its render JSON.
        File root = new File(cli).getCanonicalFile().getParentFile();
        String model = cfg.overrideAdvanced ? cfg.advanced.rifeModel : new BlurConfig.AdvancedSettings().rifeModel;
        if (!new File(new File(root, WINDOWS ? "lib/models" : "models"), model).exists())
            throw new IOException("Missing RIFE model " + model);
    }

    static void verify(String cli, File video) throws IOException, InterruptedException {
        if (!video.isFile() || video.length() == 0) throw new IOException("Blur produced no video");
        String result = query(tool(cli, "ffprobe"), "-v", "error", "-select_streams", "v:0",
                "-read_intervals", "%+#1", "-show_entries", "packet=size", "-of", "csv=p=0", video.getAbsolutePath());
        if (!result.trim().matches("(?s)[1-9][0-9]*.*")) throw new IOException("Output has no video packets");
    }

    static File convert(String cli, BlurJob job, Path work) throws IOException, InterruptedException {
        File input = job.inputFile;
        if (!input.getName().toLowerCase(Locale.ROOT).endsWith(".aethervid")) return input;
        job.statusDetail = "Converting legacy recording";
        File output = work.resolve("legacy.mp4").toFile();
        try (RandomAccessFile data = new RandomAccessFile(input, "r")) {
            if (data.readInt() != 0x41455456 || data.readUnsignedShort() != 1)
                throw new IOException("Unsupported Aether recording");
            long first = -1, last = -1, frames = 0;
            while (data.getFilePointer() < data.length()) {
                long time = data.readLong();
                int len = data.readInt();
                if (time < last || len <= 0 || len > 4194304 || len > data.length() - data.getFilePointer())
                    throw new IOException("Invalid Aether recording frame");
                if (frames++ == 0) first = time;
                last = time;
                data.seek(data.getFilePointer() + len);
                if (job.status == JobStatus.CANCELLED) throw new IOException("Cancelled");
            }
            if (frames == 0) throw new IOException("Empty Aether recording");
            double fps = last > first ? (frames - 1) * 1000.0 / (last - first) : 30;
            data.seek(6);
            Process p = new ProcessBuilder(tool(cli, "ffmpeg"), "-y", "-v", "error", "-f", "image2pipe",
                "-framerate", Double.toString(Math.max(1, Math.min(240, fps))), "-vcodec", "mjpeg", "-i", "-",
                "-vf", "pad=ceil(iw/2)*2:ceil(ih/2)*2", "-c:v", "libx264", "-preset", "veryfast",
                "-crf", "16", "-pix_fmt", "yuv420p", output.getAbsolutePath())
                .redirectErrorStream(true).redirectOutput(work.resolve("convert.log").toFile()).start();
            job.process = p;
            try {
                try (OutputStream pipe = new BufferedOutputStream(p.getOutputStream())) {
                    byte[] buf = new byte[65536];
                    for (long i = 0; i < frames; i++) {
                        if (job.status == JobStatus.CANCELLED) throw new IOException("Cancelled");
                        data.readLong();
                        for (int left = data.readInt(); left > 0;) {
                            int n = Math.min(left, buf.length);
                            data.readFully(buf, 0, n);
                            pipe.write(buf, 0, n);
                            left -= n;
                        }
                    }
                }
                if (!p.waitFor(60, TimeUnit.SECONDS) || p.exitValue() != 0) throw new IOException("Legacy conversion failed");
            } finally {
                if (p.isAlive()) p.destroyForcibly().waitFor(2, TimeUnit.SECONDS);
                job.process = null;
            }
        }
        return output;
    }

    static BufferedImage preview(Path work) {
        try (Stream<Path> paths = Files.find(work, 3, (file, attrs) ->
                attrs.isRegularFile() && file.endsWith("blur_preview.jpg"))) {
            Path frame = paths.findFirst().orElse(null);
            if (frame == null) return null;
            try (ImageInputStream image = ImageIO.createImageInputStream(frame.toFile())) {
                if (image == null) return null;
                java.util.Iterator<ImageReader> readers = ImageIO.getImageReaders(image);
                if (!readers.hasNext()) return null;
                ImageReader reader = readers.next();
                try {
                    reader.setInput(image, true, true);
                    ImageReadParam params = reader.getDefaultReadParam();
                    // Keep roughly 2x the displayed card size instead of decoding full 4K frames.
                    int step = Math.max(1, Math.max(reader.getWidth(0) / 176, reader.getHeight(0) / 104));
                    params.setSourceSubsampling(step, step, 0, 0);
                    return reader.read(0, params);
                } finally {
                    reader.dispose();
                }
            }
        } catch (IOException | UncheckedIOException ignored) { /* CLI may already have removed its preview. */ }
        return null;
    }

    static void cleanup(Path work) {
        if (work == null) return;
        try (Stream<Path> files = Files.walk(work)) {
            files.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
        } catch (IOException | UncheckedIOException ignored) {}
    }
}
