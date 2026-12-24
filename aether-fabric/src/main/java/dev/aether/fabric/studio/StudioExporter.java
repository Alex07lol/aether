package dev.aether.fabric.studio;

import dev.aether.fabric.service.NotificationService;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Exports live OpenGL viewport frames to MP4 via FFmpeg (raw RGB24 stdin pipe),
 * or falls back to a PNG image sequence if FFmpeg is unavailable.
 */
public final class StudioExporter {

    private static final StudioExporter INSTANCE = new StudioExporter();

    private final Object lock = new Object();
    private volatile boolean exporting;
    private volatile boolean usingFfmpeg;
    private int targetWidth;
    private int targetHeight;
    private int targetFps = 60;
    private long framesExported;
    private long lastFrameCaptureNs;
    private File outputTarget;
    private Process ffmpegProcess;
    private OutputStream ffmpegStdin;
    private ArrayBlockingQueue<byte[]> frameQueue;
    private Thread encoderThread;
    private ByteBuffer readBuffer;
    private String lastStatus = "Idle";

    private StudioExporter() {}

    public static StudioExporter instance() {
        return INSTANCE;
    }

    public boolean isExporting() {
        return exporting;
    }

    public long framesExported() {
        return framesExported;
    }

    public String lastStatus() {
        return lastStatus;
    }

    public File outputTarget() {
        return outputTarget;
    }

    public static File exportsDir(File gameDir) {
        File dir = new File(new File(gameDir != null ? gameDir : new File("."), "aether"), "exports");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    public static String findFfmpeg(File gameDir) {
        String[] candidates = {
            new File(new File(gameDir != null ? gameDir : new File("."), "aether/ffmpeg"), "ffmpeg.exe").getAbsolutePath(),
            new File(new File(gameDir != null ? gameDir : new File("."), "aether/ffmpeg"), "ffmpeg").getAbsolutePath(),
            "ffmpeg"
        };
        for (String bin : candidates) {
            try {
                Process p = new ProcessBuilder(bin, "-version").redirectErrorStream(true).start();
                if (p.waitFor(2, TimeUnit.SECONDS) && p.exitValue() == 0) {
                    return bin;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    public void startLiveCapture(File gameDir, int width, int height, int fps) {
        synchronized (lock) {
            if (exporting) return;
            // H.264 yuv420p requires even dimensions
            this.targetWidth = Math.max(2, width & ~1);
            this.targetHeight = Math.max(2, height & ~1);
            this.targetFps = Math.max(15, Math.min(120, fps));
            this.framesExported = 0L;
            this.lastFrameCaptureNs = 0L;
            this.readBuffer = BufferUtils.createByteBuffer(this.targetWidth * this.targetHeight * 3);
            this.frameQueue = new ArrayBlockingQueue<byte[]>(12);

            File dir = exportsDir(gameDir);
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
            String ffmpeg = findFfmpeg(gameDir);
            if (ffmpeg != null) {
                File mp4 = new File(dir, "aether-studio-" + stamp + ".mp4");
                try {
                    ProcessBuilder pb = new ProcessBuilder(
                        ffmpeg, "-y",
                        "-f", "rawvideo",
                        "-pix_fmt", "rgb24",
                        "-s", this.targetWidth + "x" + this.targetHeight,
                        "-r", Integer.toString(this.targetFps),
                        "-i", "-",
                        "-vf", "vflip",
                        "-c:v", "libx264",
                        "-preset", "veryfast",
                        "-crf", "18",
                        "-pix_fmt", "yuv420p",
                        mp4.getAbsolutePath()
                    );
                    pb.redirectErrorStream(true);
                    this.ffmpegProcess = pb.start();
                    this.ffmpegStdin = new BufferedOutputStream(this.ffmpegProcess.getOutputStream(), 1024 * 1024);
                    this.outputTarget = mp4;
                    this.usingFfmpeg = true;
                    this.exporting = true;
                    this.lastStatus = "Exporting MP4 (" + this.targetWidth + "x" + this.targetHeight + " @ " + this.targetFps + "fps)";
                    startEncoderThread();
                    NotificationService.push(NotificationService.Level.INFO, "Aether Studio",
                        "MP4 export started: " + mp4.getName(), 2500L);
                    return;
                } catch (IOException ignored) {
                    // Fall through to PNG sequence
                }
            }

            File pngDir = new File(dir, "aether-studio-" + stamp + "_frames");
            pngDir.mkdirs();
            this.outputTarget = pngDir;
            this.usingFfmpeg = false;
            this.exporting = true;
            this.lastStatus = "Exporting PNG frames (FFmpeg not found)";
            startEncoderThread();
            NotificationService.push(NotificationService.Level.WARNING, "Aether Studio",
                "FFmpeg missing; exporting PNG frames to " + pngDir.getName(), 3500L);
        }
    }

    /** Must be called on the OpenGL render thread once per rendered frame. */
    public void captureRenderFrame(int framebufferW, int framebufferH) {
        if (!exporting) return;
        long now = System.nanoTime();
        long minIntervalNs = 1_000_000_000L / Math.max(1, targetFps);
        if (lastFrameCaptureNs != 0L && (now - lastFrameCaptureNs) < (minIntervalNs / 2L)) {
            return;
        }
        lastFrameCaptureNs = now;

        int capW = Math.min(targetWidth, Math.max(2, framebufferW & ~1));
        int capH = Math.min(targetHeight, Math.max(2, framebufferH & ~1));
        if (capW != targetWidth || capH != targetHeight) {
            return; // Keep stream resolution constant for FFmpeg
        }

        ByteBuffer buf = readBuffer;
        if (buf == null) return;
        buf.clear();
        GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
        GL11.glReadPixels(0, 0, capW, capH, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, buf);
        byte[] frame = new byte[capW * capH * 3];
        buf.get(frame);
        if (frameQueue.offer(frame)) {
            framesExported++;
        }
    }

    public void stop() {
        Thread joinTarget;
        synchronized (lock) {
            if (!exporting) return;
            exporting = false;
            joinTarget = encoderThread;
        }
        if (joinTarget != null) {
            try {
                joinTarget.join(4000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (lock) {
            if (usingFfmpeg && ffmpegStdin != null) {
                try {
                    ffmpegStdin.flush();
                    ffmpegStdin.close();
                } catch (IOException ignored) {
                }
                ffmpegStdin = null;
            }
            if (ffmpegProcess != null) {
                try {
                    ffmpegProcess.waitFor(5, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                ffmpegProcess.destroy();
                ffmpegProcess = null;
            }
            lastStatus = "Saved " + (outputTarget != null ? outputTarget.getName() : "export")
                + " (" + framesExported + " frames)";
            NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio", lastStatus, 3500L);
        }
    }

    private void startEncoderThread() {
        encoderThread = new Thread(this::encodeLoop, "Aether-Studio-Encoder");
        encoderThread.setDaemon(true);
        encoderThread.start();
    }

    private void encodeLoop() {
        int pngIndex = 0;
        while (exporting || !frameQueue.isEmpty()) {
            byte[] frame;
            try {
                frame = frameQueue.poll(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                break;
            }
            if (frame == null) continue;
            if (usingFfmpeg) {
                OutputStream out = ffmpegStdin;
                if (out == null) break;
                try {
                    out.write(frame);
                } catch (IOException e) {
                    lastStatus = "FFmpeg pipe error: " + e.getMessage();
                    exporting = false;
                    break;
                }
            } else if (outputTarget != null) {
                writePngFrame(outputTarget, ++pngIndex, targetWidth, targetHeight, frame);
            }
        }
    }

    private static void writePngFrame(File dir, int index, int w, int h, byte[] rgb) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        int[] pixels = new int[w * h];
        for (int y = 0; y < h; y++) {
            int srcRow = (h - 1 - y) * w * 3;
            int dstRow = y * w;
            for (int x = 0; x < w; x++) {
                int i = srcRow + x * 3;
                int r = rgb[i] & 0xFF;
                int g = rgb[i + 1] & 0xFF;
                int b = rgb[i + 2] & 0xFF;
                pixels[dstRow + x] = (r << 16) | (g << 8) | b;
            }
        }
        img.setRGB(0, 0, w, h, pixels, 0, w);
        File out = new File(dir, String.format(Locale.ROOT, "frame_%06d.png", index));
        try {
            ImageIO.write(img, "png", out);
        } catch (IOException ignored) {
        }
    }
}
