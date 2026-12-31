package dev.aether.fabric.studio.audio;

import dev.aether.fabric.studio.StudioExporter;
import dev.aether.fabric.studio.TimelineMedia;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.SourceDataLine;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Lightweight audio preview player for Aether Studio Editor using FFmpeg PCM decoding
 * and JavaSound {@link SourceDataLine} synced to the Studio playhead.
 */
public final class AudioPreviewPlayer {

    private File mediaFile;
    private String ffmpeg;
    private boolean hasAudio;
    private volatile Process decodeProc;
    private volatile SourceDataLine line;
    private volatile Thread worker;
    private volatile long generation;

    public synchronized void load(File gameDir, File mp4File) {
        stop();
        this.mediaFile = mp4File;
        this.ffmpeg = StudioExporter.findFfmpeg(gameDir);
        boolean probed = false;
        if (ffmpeg != null && mp4File != null && mp4File.isFile()) {
            try {
                probed = TimelineMedia.hasAudio(ffmpeg, mp4File, 0);
            } catch (Exception ignored) {
            }
        }
        this.hasAudio = probed;
    }

    public synchronized void start(long startMs, float speed) {
        stop();
        if (!hasAudio || ffmpeg == null || mediaFile == null || !mediaFile.isFile()) return;
        final long gen = ++generation;
        final File target = mediaFile;
        final String ff = ffmpeg;
        final float clampedSpeed = Math.max(0.5F, Math.min(2.0F, speed));

        Thread t = new Thread(() -> runDecode(gen, ff, target, startMs, clampedSpeed), "Aether-Studio-AudioPreview");
        t.setDaemon(true);
        worker = t;
        t.start();
    }

    public synchronized void stop() {
        generation++;
        Process p = decodeProc;
        decodeProc = null;
        if (p != null) {
            p.destroyForcibly();
        }
        SourceDataLine dl = line;
        line = null;
        if (dl != null) {
            try {
                dl.stop();
                dl.flush();
                dl.close();
            } catch (Throwable ignored) {
            }
        }
        worker = null;
    }

    private void runDecode(long gen, String ff, File target, long startMs, float speed) {
        Process p = null;
        SourceDataLine dl = null;
        try {
            AudioFormat fmt = new AudioFormat(48000, 16, 2, true, false);
            DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
            if (!AudioSystem.isLineSupported(info)) return;
            dl = (SourceDataLine) AudioSystem.getLine(info);
            dl.open(fmt, 16384);
            if (gen != generation) {
                dl.close();
                return;
            }
            dl.start();
            line = dl;

            List<String> cmd = new ArrayList<String>();
            cmd.add(ff);
            cmd.add("-nostdin");
            cmd.add("-loglevel"); cmd.add("error");
            if (startMs > 0L) {
                cmd.add("-ss"); cmd.add(String.format(Locale.ROOT, "%.3f", startMs / 1000.0D));
            }
            cmd.add("-i"); cmd.add(target.getAbsolutePath());
            cmd.add("-vn");
            if (Math.abs(speed - 1.0F) > 0.01F) {
                cmd.add("-filter:a");
                cmd.add(String.format(Locale.ROOT, "atempo=%.3f", speed));
            }
            cmd.add("-ac"); cmd.add("2");
            cmd.add("-ar"); cmd.add("48000");
            cmd.add("-f"); cmd.add("s16le");
            cmd.add("pipe:1");

            p = new ProcessBuilder(cmd).start();
            if (gen != generation) {
                p.destroyForcibly();
                return;
            }
            decodeProc = p;
            byte[] buf = new byte[4096];
            try (InputStream in = p.getInputStream()) {
                int n;
                while (gen == generation && (n = in.read(buf)) != -1) {
                    if (n > 0) {
                        dl.write(buf, 0, n);
                    }
                }
            }
            if (gen == generation) {
                dl.drain();
            }
        } catch (Throwable ignored) {
        } finally {
            if (p != null && p.isAlive()) p.destroyForcibly();
            if (decodeProc == p) decodeProc = null;
            if (dl != null) {
                try {
                    dl.stop();
                    dl.close();
                } catch (Throwable ignored) {
                }
            }
            if (line == dl) line = null;
        }
    }
}
