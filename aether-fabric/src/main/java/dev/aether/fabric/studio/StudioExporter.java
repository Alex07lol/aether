package dev.aether.fabric.studio;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.encode.EncoderRegistry;
import dev.aether.fabric.studio.jobs.RenderQueueManager;
import dev.aether.fabric.studio.timeline.TimelineProject;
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
    private volatile RenderQueueManager.Job activeJob;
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

    boolean isLiveCapture() {
        return exporting && encoderThread != null && encoderThread.isAlive();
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
            this.targetFps = Math.max(15, Math.min(240, fps));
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
                        ffmpeg, "-y", "-loglevel", "error",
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
                        "-movflags", "+faststart",
                        mp4.getAbsolutePath()
                    );
                    pb.redirectErrorStream(true);
                    this.ffmpegProcess = pb.start();
                    drainAsync(this.ffmpegProcess);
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
        RenderQueueManager.Job job = activeJob;
        if (job != null) {
            RenderQueueManager.instance().cancel(job.id);
            return;
        }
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
                    ffmpegProcess.waitFor(15, TimeUnit.SECONDS);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                if (ffmpegProcess.isAlive()) {
                    ffmpegProcess.destroy();
                }
                ffmpegProcess = null;
            }
            lastStatus = "Saved " + (outputTarget != null ? outputTarget.getName() : "export")
                + " (" + framesExported + " frames)";
            NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio", lastStatus, 3500L);
        }
    }

    /**
     * Exports an existing recording (.mp4 or .aethervid) to a finalized H.264 MP4 in {@code aether/exports/}.
     */
    public void exportClipAsync(File gameDir, File replayFile, int targetHeight, int fps) {
        exportClipAsync(gameDir, replayFile, targetHeight, fps, null, 0L);
    }

    public void exportClipAsync(File gameDir, File replayFile, int targetHeight, int fps,
                                RenderQueueManager.Job job, long durationMs) {
        if (exporting || replayFile == null) return;
        String ffmpeg = findFfmpeg(gameDir);
        if (ffmpeg == null) {
            lastStatus = "FFmpeg not found";
            if (job != null) {
                job.status = RenderQueueManager.Status.FAILED;
                job.errorMessage = "FFmpeg not found";
            }
            NotificationService.push(NotificationService.Level.ERROR, "Aether Studio", "FFmpeg is required for MP4 export", 3000L);
            return;
        }
        File srcMp4 = ReplaySession.mp4FileFor(replayFile);
        File srcVid = ReplaySession.videoFileFor(replayFile);
        boolean hasMp4 = srcMp4 != null && srcMp4.isFile() && srcMp4.length() > 0L;
        boolean hasVid = srcVid != null && srcVid.isFile() && srcVid.length() > 0L;
        if (!hasMp4 && !hasVid) {
            lastStatus = "No video in selected clip";
            if (job != null) {
                job.status = RenderQueueManager.Status.FAILED;
                job.errorMessage = "No video track";
            }
            NotificationService.push(NotificationService.Level.WARNING, "Aether Studio", "Selected clip has no video track", 3000L);
            return;
        }

        File outDir = exportsDir(gameDir);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        File outMp4 = new File(outDir, "aether-export-" + stamp + ".mp4");
        exporting = true;
        outputTarget = outMp4;
        lastStatus = "Exporting " + outMp4.getName() + "...";
        if (job != null) {
            activeJob = job;
            job.status = RenderQueueManager.Status.RUNNING;
            job.startedAtMs = System.currentTimeMillis();
            job.progress = 0.01F;
        }
        final long totalUs = Math.max(100_000L, durationMs * 1000L);

        Thread t = new Thread(() -> {
            Process proc = null;
            try {
                if (hasMp4) {
                    String vf = targetHeight > 0 ? ("scale=-2:" + targetHeight + ",fps=" + fps) : ("fps=" + fps);
                    ProcessBuilder pb = new ProcessBuilder(
                        ffmpeg, "-y", "-loglevel", "error",
                        "-progress", "pipe:1", "-nostats",
                        "-i", srcMp4.getAbsolutePath(),
                        "-vf", vf,
                        "-c:v", "libx264",
                        "-preset", "fast",
                        "-crf", "16",
                        "-pix_fmt", "yuv420p",
                        "-movflags", "+faststart",
                        outMp4.getAbsolutePath()
                    );
                    pb.redirectErrorStream(true);
                    proc = pb.start();
                    if (job != null && !job.attach(proc)) return;
                    drainProgress(proc, job, totalUs);
                } else {
                    String vf = targetHeight > 0 ? ("scale=-2:" + targetHeight) : "null";
                    ProcessBuilder pb = new ProcessBuilder(
                        ffmpeg, "-y", "-loglevel", "error",
                        "-progress", "pipe:1", "-nostats",
                        "-f", "image2pipe", "-vcodec", "mjpeg",
                        "-r", "30",
                        "-i", "-",
                        "-vf", vf,
                        "-r", Integer.toString(fps),
                        "-c:v", "libx264",
                        "-preset", "fast",
                        "-crf", "16",
                        "-pix_fmt", "yuv420p",
                        "-movflags", "+faststart",
                        outMp4.getAbsolutePath()
                    );
                    pb.redirectErrorStream(true);
                    proc = pb.start();
                    if (job != null && !job.attach(proc)) return;
                    final Process pRef = proc;
                    new Thread(() -> drainProgress(pRef, job, totalUs), "Aether-Export-Progress").start();
                    try (java.io.DataInputStream in = new java.io.DataInputStream(
                            new java.io.BufferedInputStream(new java.io.FileInputStream(srcVid)));
                         OutputStream out = new BufferedOutputStream(proc.getOutputStream(), 65536)) {
                        if (in.readInt() == 0x41455456) {
                            in.readShort();
                            while (true) {
                                try {
                                    in.readLong();
                                    int len = in.readInt();
                                    if (len <= 0 || len > 4 * 1024 * 1024) break;
                                    byte[] jpg = new byte[len];
                                    in.readFully(jpg);
                                    out.write(jpg);
                                } catch (java.io.EOFException eof) {
                                    break;
                                }
                            }
                        }
                        out.flush();
                    }
                }
                int code = proc.waitFor();
                if (job != null && job.status == RenderQueueManager.Status.CANCELLED) {
                    lastStatus = "Export cancelled";
                } else if (code == 0 && outMp4.isFile() && outMp4.length() > 0L) {
                    if (job != null) {
                        job.progress = 1.0F;
                        job.timeline = null;
                        job.status = RenderQueueManager.Status.COMPLETED;
                    }
                    lastStatus = "Exported " + outMp4.getName();
                    NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio", lastStatus, 3500L);
                } else {
                    if (job != null) {
                        job.status = RenderQueueManager.Status.FAILED;
                        job.errorMessage = "Exit code " + code;
                    }
                    lastStatus = "Export failed (code " + code + ")";
                    NotificationService.push(NotificationService.Level.ERROR, "Aether Studio", lastStatus, 3500L);
                }
            } catch (Throwable e) {
                if (job != null && job.status != RenderQueueManager.Status.CANCELLED) {
                    job.status = RenderQueueManager.Status.FAILED;
                    job.errorMessage = e.getMessage();
                }
                lastStatus = "Export error: " + e.getMessage();
            } finally {
                if (job != null) job.activeProcess = null;
                activeJob = null;
                if (proc != null && proc.isAlive()) proc.destroy();
                exporting = false;
            }
        }, "Aether-Studio-Clip-Export");
        t.setDaemon(true);
        t.start();
    }

    /**
     * Exports an immutable snapshot of edited {@link TimelineProject.Clip}s using FFmpeg's
     * {@code filter_complex} (trim, speed, transitions, concat) so deleted/split sections
     * and clip ordering are faithfully reflected in the output MP4.
     */
    public void exportTimelineAsync(File gameDir, java.util.List<TimelineProject.Clip> snapshotClips,
                                    int targetHeight, int fps, RenderQueueManager.Job job) {
        if (exporting || snapshotClips == null || snapshotClips.isEmpty()) return;
        String ffmpeg = findFfmpeg(gameDir);
        if (ffmpeg == null) {
            lastStatus = "FFmpeg not found";
            if (job != null) {
                job.status = RenderQueueManager.Status.FAILED;
                job.errorMessage = "FFmpeg not found";
            }
            return;
        }
        final java.util.List<TimelineProject.Clip> videoClips = new java.util.ArrayList<TimelineProject.Clip>();
        long totalDurationMs = 0L;
        for (TimelineProject.Clip c : snapshotClips) {
            if (c.track == TimelineProject.TrackType.VIDEO) {
                File src = ReplaySession.mp4FileFor(new File(c.sourcePath));
                if (src != null && src.isFile() && src.length() > 0L) {
                    videoClips.add(c);
                    totalDurationMs += c.durationMs();
                }
            }
        }
        if (videoClips.isEmpty()) {
            TimelineProject.Clip only = snapshotClips.get(0);
            if ((job != null && job.timeline != null && job.timeline.blend > 1) || snapshotClips.size() != 1 || only.inMs != 0 || only.speed != 1F
                    || only.outMs < (job != null && job.timeline != null
                            ? job.timeline.sourceDuration : ReplayPlayer.instance().durationMs())) {
                lastStatus = "Edited timelines require an MP4 source";
                if (job != null) {
                    job.status = RenderQueueManager.Status.FAILED;
                    job.errorMessage = lastStatus;
                }
                return;
            }
            // Fallback to single clip export if source is legacy .aethervid
            exportClipAsync(gameDir, new File(snapshotClips.get(0).sourcePath), targetHeight, fps, job,
                snapshotClips.get(0).durationMs());
            return;
        }

        File outDir = exportsDir(gameDir);
        String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        File outMp4 = new File(outDir, "aether-timeline-" + stamp + ".mp4");
        exporting = true;
        outputTarget = outMp4;
        lastStatus = "Exporting timeline...";
        if (job != null) {
            activeJob = job;
            job.status = RenderQueueManager.Status.RUNNING;
            job.startedAtMs = System.currentTimeMillis();
            job.progress = 0.01F;
        }
        final long totalUs = Math.max(100_000L, totalDurationMs * 1000L);

        Thread t = new Thread(() -> {
            Process proc = null;
            try {
                java.util.List<String> cmd = new java.util.ArrayList<String>();
                cmd.add(ffmpeg);
                cmd.add("-y");
                cmd.add("-loglevel"); cmd.add("error");
                cmd.add("-progress"); cmd.add("pipe:1");
                cmd.add("-nostats");

                StringBuilder filter = new StringBuilder();
                File source = ReplaySession.mp4FileFor(new File(videoClips.get(0).sourcePath));
                int selected = job != null && job.timeline != null ? job.timeline.tracks : 1;
                int tracks = 0;
                for (int track = 0; track < 3; track++) {
                    if (job != null && job.status == RenderQueueManager.Status.CANCELLED) return;
                    if ((selected & (1 << track)) != 0 && TimelineMedia.hasAudio(ffmpeg, source, track))
                        tracks |= 1 << track;
                }
                if (job != null && job.status == RenderQueueManager.Status.CANCELLED) return;
                String mix = TimelineMedia.blend(job != null && job.timeline != null ? job.timeline.blend : 1);
                StringBuilder concatIn = new StringBuilder();
                int idx = 0;
                for (TimelineProject.Clip c : videoClips) {
                    File mp4 = ReplaySession.mp4FileFor(new File(c.sourcePath));
                    if (!source.equals(mp4)) throw new IOException("Mixed recording sources are unsupported");
                    TimelineMedia.input(cmd, mp4, c.inMs, c.outMs);
                    filter.append(String.format(Locale.ROOT,
                        "[%d:v]setpts=(PTS-STARTPTS)*%.4f", idx, 1.0D / c.speed));
                    filter.append(mix);
                    if (targetHeight > 0) {
                        filter.append(",scale=-2:").append(targetHeight);
                    }
                    filter.append(",fps=").append(fps).append(",setsar=1");
                    if (c.transition == TimelineProject.Transition.FADE_IN) {
                        filter.append(",fade=t=in:st=0:d=0.4");
                    } else if (c.transition == TimelineProject.Transition.FADE_OUT) {
                        double durSec = c.durationMs() / 1000.0D;
                        filter.append(String.format(Locale.ROOT, ",fade=t=out:st=%.3f:d=0.4", Math.max(0.0D, durSec - 0.4D)));
                    }
                    filter.append("[v").append(idx).append("];");
                    concatIn.append("[v").append(idx).append("]");
                    TimelineMedia.appendTracks(filter, concatIn, tracks, idx, c.speed, c.durationMs());
                    idx++;
                }
                TimelineMedia.finish(filter, concatIn, idx, tracks);

                EncoderRegistry.EncoderInfo enc = EncoderRegistry.preferredH264(ffmpeg);
                cmd.add("-filter_complex"); cmd.add(filter.toString());
                cmd.add("-map"); cmd.add("[outv]");
                if (tracks != 0) {
                    for (int track = 0; track < 3; track++) {
                        if ((tracks & (1 << track)) != 0) {
                            cmd.add("-map"); cmd.add("[outa" + track + "]");
                        }
                    }
                    cmd.add("-c:a"); cmd.add("aac");
                    cmd.add("-b:a"); cmd.add("192k");
                }
                cmd.add("-c:v"); cmd.add(enc.id);
                if ("libx264".equals(enc.id)) {
                    cmd.add("-preset"); cmd.add("fast");
                    cmd.add("-crf"); cmd.add("16");
                }
                cmd.add("-pix_fmt"); cmd.add("yuv420p");
                cmd.add("-movflags"); cmd.add("+faststart");
                cmd.add(outMp4.getAbsolutePath());

                ProcessBuilder pb = new ProcessBuilder(cmd);
                pb.redirectErrorStream(true);
                proc = pb.start();
                if (job != null && !job.attach(proc)) return;
                drainProgress(proc, job, totalUs);

                int code = proc.waitFor();
                if (job != null && job.status == RenderQueueManager.Status.CANCELLED) {
                    lastStatus = "Export cancelled";
                } else if (code == 0 && outMp4.isFile() && outMp4.length() > 0L) {
                    if (job != null) {
                        job.progress = 1.0F;
                        job.timeline = null;
                        job.status = RenderQueueManager.Status.COMPLETED;
                    }
                    lastStatus = "Exported " + outMp4.getName();
                    NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio", lastStatus, 3500L);
                } else {
                    if (job != null) {
                        job.status = RenderQueueManager.Status.FAILED;
                        job.errorMessage = "Exit code " + code;
                    }
                    lastStatus = "Export failed (code " + code + ")";
                    NotificationService.push(NotificationService.Level.ERROR, "Aether Studio", lastStatus, 3500L);
                }
            } catch (Throwable e) {
                if (job != null && job.status != RenderQueueManager.Status.CANCELLED) {
                    job.status = RenderQueueManager.Status.FAILED;
                    job.errorMessage = e.getMessage();
                }
                lastStatus = "Export error: " + e.getMessage();
            } finally {
                if (job != null) job.activeProcess = null;
                activeJob = null;
                if (proc != null && proc.isAlive()) proc.destroy();
                exporting = false;
            }
        }, "Aether-Studio-Timeline-Export");
        t.setDaemon(true);
        t.start();
    }

    private static void drainProgress(Process proc, RenderQueueManager.Job job, long totalUs) {
        try (java.io.BufferedReader br = new java.io.BufferedReader(
                new java.io.InputStreamReader(proc.getInputStream()))) {
            String line;
            while ((line = br.readLine()) != null) {
                if (job != null && line.startsWith("out_time_us=")) {
                    try {
                        long us = Long.parseLong(line.substring("out_time_us=".length()).trim());
                        if (us >= 0L) {
                            job.progress = Math.max(0.01F, Math.min(0.99F, (float) us / totalUs));
                        }
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
        } catch (IOException ignored) {
        }
    }

    /** Drains process stdout/stderr on a daemon thread so FFmpeg never blocks on a full pipe (Java 8 safe). */
    public static void drainAsync(Process proc) {
        if (proc == null) return;
        Thread t = new Thread(() -> {
            try (java.io.InputStream in = proc.getInputStream()) {
                byte[] buf = new byte[4096];
                while (in.read(buf) != -1) {
                    // discard
                }
            } catch (IOException ignored) {
            }
        }, "Aether-FFmpeg-Drain");
        t.setDaemon(true);
        t.start();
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
