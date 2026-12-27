package dev.aether.fabric.studio;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.capture.FramePacer;
import dev.aether.fabric.studio.capture.PboFramePool;
import dev.aether.fabric.studio.encode.EncoderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPOutputStream;

/**
 * Live bounded replay recorder & clip manager for Aether Studio.
 * Captures player/entity state frames into {@link BoundedRecordQueue} and flushes
 * asynchronously to {@code <gameDir>/aether/replays/*.aetherrec}.
 */
public final class ReplaySession {

    public enum LifecycleState { IDLE, STARTING, RECORDING, FINALIZING, COMPLETE, FAILED, CANCELLED }

    private static final long MEMORY_BUDGET_BYTES = 8L * 1024L * 1024L;
    private static final long VIDEO_POOL_BUDGET_BYTES = 128L * 1024L * 1024L;
    private static final ReplaySession INSTANCE = new ReplaySession();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> INSTANCE.stop(), "Aether-Studio-Shutdown"));
    }

    private final Object lock = new Object();
    private volatile LifecycleState state = LifecycleState.IDLE;
    private boolean recording;
    private long startMs;
    private long framesRecorded;
    private long bytesWritten;
    private File activeFile;
    private File activeVideoFile;
    private File activeMp4File;
    private File manifestFile;
    private BoundedRecordQueue queue;
    private DataOutputStream fileOut;
    private DataOutputStream videoOut;
    private Process ffmpegProcess;
    private OutputStream ffmpegStdin;
    private boolean usingFfmpeg;
    private int activeCapW;
    private int activeCapH;
    private int activeFps;
    private Thread writerThread;
    private Thread videoThread;
    private ArrayBlockingQueue<RawVideoFrame> videoQueue;
    private final PboFramePool framePool = new PboFramePool(VIDEO_POOL_BUDGET_BYTES);
    private FramePacer framePacer = new FramePacer(60);
    private Framebuffer captureFbo;
    private int captureFboW;
    private int captureFboH;
    private int targetHeight = 1080; // 0 = Native, 720, 1080, 1440, 2160
    private int targetFps = 60;      // 30, 60, 120
    private final InstantReplayRing instantRing = new InstantReplayRing(60, 64L * 1024L * 1024L);
    private int segmentCounter;

    private static final class RawVideoFrame {
        final long timeMs;
        final int w;
        final int h;
        final byte[] rgb;
        RawVideoFrame(long timeMs, int w, int h, byte[] rgb) {
            this.timeMs = timeMs;
            this.w = w;
            this.h = h;
            this.rgb = rgb;
        }
    }

    private ReplaySession() {}

    public static ReplaySession instance() {
        return INSTANCE;
    }

    public boolean isRecording() {
        synchronized (lock) {
            return recording;
        }
    }

    public long framesRecorded() {
        synchronized (lock) {
            return framesRecorded;
        }
    }

    public long bytesWritten() {
        synchronized (lock) {
            return bytesWritten;
        }
    }

    public long elapsedSeconds() {
        synchronized (lock) {
            return recording ? Math.max(0L, (System.currentTimeMillis() - startMs) / 1000L) : 0L;
        }
    }

    public File activeFile() {
        synchronized (lock) {
            return activeFile;
        }
    }

    public static File replaysDir(File gameDir) {
        File dir = new File(new File(gameDir != null ? gameDir : new File("."), "aether"), "replays");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    public static File videoFileFor(File replayFile) {
        if (replayFile == null) return null;
        String name = replayFile.getName();
        if (!name.endsWith(".aetherrec")) return null;
        return new File(replayFile.getParentFile(), name.substring(0, name.length() - ".aetherrec".length()) + ".aethervid");
    }

    public static File mp4FileFor(File replayFile) {
        if (replayFile == null) return null;
        String name = replayFile.getName();
        if (!name.endsWith(".aetherrec")) return null;
        return new File(replayFile.getParentFile(), name.substring(0, name.length() - ".aetherrec".length()) + ".mp4");
    }

    public int targetHeight() { return targetHeight; }
    public int targetFps() { return targetFps; }

    public String resolutionLabel() {
        return targetHeight <= 0 ? "Native" : (targetHeight + "p");
    }

    public void cycleResolution() {
        if (targetHeight == 1080) targetHeight = 1440;
        else if (targetHeight == 1440) targetHeight = 2160;
        else if (targetHeight == 2160) targetHeight = 0; // Native
        else if (targetHeight == 0) targetHeight = 720;
        else targetHeight = 1080;
    }

    public void cycleFps() {
        if (targetFps == 60) targetFps = 120;
        else if (targetFps == 120) targetFps = 30;
        else targetFps = 60;
    }

    public static List<File> listRecordings(File gameDir) {
        File dir = replaysDir(gameDir);
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return Collections.emptyList();
        List<File> out = new ArrayList<File>();
        for (File f : files) {
            if (f.isFile() && f.getName().endsWith(".aetherrec")) {
                out.add(f);
            }
        }
        Arrays.sort(out.toArray(new File[0]), (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        Collections.sort(out, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    public void start(Minecraft mc) {
        synchronized (lock) {
            if (recording) return;
            File gameDir = mc != null ? mc.mcDataDir : new File(".");
            File dir = replaysDir(gameDir);
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
            state = LifecycleState.STARTING;
            activeFile = new File(dir, "replay-" + stamp + ".aetherrec");
            activeVideoFile = new File(dir, "replay-" + stamp + ".aethervid");
            activeMp4File = new File(dir, "replay-" + stamp + ".mp4");
            manifestFile = new File(dir, "session-" + stamp);
            queue = new BoundedRecordQueue(MEMORY_BUDGET_BYTES);
            videoQueue = new ArrayBlockingQueue<RawVideoFrame>(16);
            framesRecorded = 0L;
            bytesWritten = 0L;
            activeCapW = 0;
            activeCapH = 0;
            activeFps = targetFps;
            framePacer = new FramePacer(activeFps);
            framePacer.reset(System.nanoTime());
            usingFfmpeg = false;
            startMs = System.currentTimeMillis();
            try {
                fileOut = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(activeFile))));
                fileOut.writeInt(0x41455452); // AETR magic
                fileOut.writeShort(1); // format v1

                int fbW = mc != null && mc.displayWidth > 0 ? mc.displayWidth : 1920;
                int fbH = mc != null && mc.displayHeight > 0 ? mc.displayHeight : 1080;
                int desiredH = targetHeight <= 0 ? fbH : targetHeight;
                int desiredW = Math.round((float) desiredH * fbW / Math.max(1, fbH));
                activeCapW = Math.max(2, desiredW & ~1);
                activeCapH = Math.max(2, desiredH & ~1);

                String ffmpeg = StudioExporter.findFfmpeg(gameDir);
                if (ffmpeg != null) {
                    EncoderRegistry.EncoderInfo enc = EncoderRegistry.preferredH264(ffmpeg);
                    List<String> cmd = new ArrayList<String>();
                    cmd.add(ffmpeg);
                    cmd.add("-y");
                    cmd.add("-loglevel"); cmd.add("error");
                    cmd.add("-f"); cmd.add("rawvideo");
                    cmd.add("-pix_fmt"); cmd.add("rgb24");
                    cmd.add("-s"); cmd.add(activeCapW + "x" + activeCapH);
                    cmd.add("-r"); cmd.add(Integer.toString(activeFps));
                    cmd.add("-i"); cmd.add("-");
                    cmd.add("-vf"); cmd.add("vflip");
                    cmd.add("-c:v"); cmd.add(enc.id);
                    if ("libx264".equals(enc.id)) {
                        cmd.add("-preset"); cmd.add("ultrafast");
                        cmd.add("-crf"); cmd.add("16");
                    } else if (enc.id.contains("nvenc")) {
                        cmd.add("-preset"); cmd.add("p4");
                        cmd.add("-cq"); cmd.add("18");
                    }
                    cmd.add("-pix_fmt"); cmd.add("yuv420p");
                    cmd.add("-movflags"); cmd.add("+faststart");
                    cmd.add(activeMp4File.getAbsolutePath());
                    ProcessBuilder pb = new ProcessBuilder(cmd);
                    pb.redirectErrorStream(true);
                    ffmpegProcess = pb.start();
                    StudioExporter.drainAsync(ffmpegProcess);
                    ffmpegStdin = new BufferedOutputStream(ffmpegProcess.getOutputStream(), 2 * 1024 * 1024);
                    usingFfmpeg = true;
                } else {
                    videoOut = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(activeVideoFile), 65536));
                    videoOut.writeInt(0x41455456); // AETV magic
                    videoOut.writeShort(1); // video v1
                }

                StudioRecovery.writeManifest(manifestFile, "RECORDING", 0L, false);
                recording = true;
                state = LifecycleState.RECORDING;
                writerThread = new Thread(this::drainLoop, "Aether-Studio-Writer");
                writerThread.setDaemon(true);
                writerThread.start();
                videoThread = new Thread(this::videoDrainLoop, "Aether-Studio-Video");
                videoThread.setDaemon(true);
                videoThread.start();
                NotificationService.push(NotificationService.Level.INFO, "Aether Studio",
                    "Recording " + resolutionLabel() + " @ " + activeFps + "fps", 2500L);
            } catch (IOException e) {
                recording = false;
                state = LifecycleState.FAILED;
                closeQuietly();
                NotificationService.push(NotificationService.Level.ERROR, "Aether Studio", "Failed to start recording", 3000L);
            }
        }
    }

    public void tick(Minecraft mc) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            if (isRecording()) stop();
            return;
        }
        if (!isRecording()) return;

        try {
            ByteArrayOutputStream baos = new ByteArrayOutputStream(256);
            DataOutputStream dos = new DataOutputStream(baos);
            long now = System.currentTimeMillis();
            dos.writeLong(now - startMs);
            dos.writeDouble(mc.thePlayer.posX);
            dos.writeDouble(mc.thePlayer.posY);
            dos.writeDouble(mc.thePlayer.posZ);
            dos.writeFloat(mc.thePlayer.rotationYaw);
            dos.writeFloat(mc.thePlayer.rotationPitch);
            dos.writeLong(mc.theWorld.getWorldTime());

            List<Entity> entities = mc.theWorld.loadedEntityList;
            int maxEntities = Math.min(32, entities.size());
            dos.writeShort(maxEntities);
            for (int i = 0; i < maxEntities; i++) {
                Entity e = entities.get(i);
                dos.writeInt(e.getEntityId());
                dos.writeFloat((float) e.posX);
                dos.writeFloat((float) e.posY);
                dos.writeFloat((float) e.posZ);
                dos.writeFloat(e.rotationYaw);
            }
            dos.flush();
            byte[] payload = baos.toByteArray();
            synchronized (lock) {
                if (recording && queue != null) {
                    if (queue.offer(new BoundedRecordQueue.Record(BoundedRecordQueue.Priority.ESSENTIAL, now, payload))) {
                        framesRecorded++;
                        instantRing.addSegment(new InstantReplayRing.Segment(++segmentCounter, now - 50L, now, payload.length), now);
                    }
                }
            }
        } catch (IOException ignored) {
            // Skip malformed frame without stalling gameplay
        }
    }

    /** Captures a high-resolution (1080p/1440p/2160p/Native) frame using async PBO readback & monotonic pacing. */
    public void captureVideoFrame(Minecraft mc) {
        if (!recording || mc == null) return;
        Framebuffer main = mc.getFramebuffer();
        if (main == null || main.framebufferWidth <= 0 || main.framebufferHeight <= 0) return;
        int due = framePacer.framesDue(System.nanoTime());
        if (due <= 0) return;
        if (videoQueue == null || videoQueue.remainingCapacity() == 0) {
            framePacer.recordDrop();
            return;
        }

        int srcW = main.framebufferTextureWidth > 0 ? main.framebufferTextureWidth : main.framebufferWidth;
        int srcH = main.framebufferTextureHeight > 0 ? main.framebufferTextureHeight : main.framebufferHeight;
        int capW = usingFfmpeg ? activeCapW : Math.min(640, Math.max(160, main.framebufferWidth));
        int capH = usingFfmpeg ? activeCapH
            : Math.max(90, Math.round((float) capW * main.framebufferHeight / Math.max(1, main.framebufferWidth)));

        byte[] rgb = null;
        try {
            if (capW == srcW && capH == srcH) {
                main.bindFramebuffer(false);
                rgb = framePool.captureBoundFramebuffer(capW, capH);
            } else {
                if (captureFbo == null || captureFboW != capW || captureFboH != capH) {
                    if (captureFbo != null) captureFbo.deleteFramebuffer();
                    captureFbo = new Framebuffer(capW, capH, false);
                    captureFboW = capW;
                    captureFboH = capH;
                }
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.framebufferObject);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, captureFbo.framebufferObject);
                GL30.glBlitFramebuffer(0, 0, srcW, srcH, 0, 0, capW, capH,
                    GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
                captureFbo.bindFramebuffer(false);
                rgb = framePool.captureBoundFramebuffer(capW, capH);
                main.bindFramebuffer(false);
            }
        } catch (Throwable ignored) {
            main.bindFramebuffer(false);
            return;
        }
        if (rgb == null) return;
        long ts = System.currentTimeMillis() - startMs;
        for (int i = 0; i < due; i++) {
            if (!videoQueue.offer(new RawVideoFrame(ts, capW, capH, i == 0 ? rgb : rgb.clone()))) {
                framePacer.recordDrop();
                if (i == 0) framePool.release(rgb);
                break;
            }
        }
    }

    public LifecycleState state() { return state; }
    public long droppedFrames() { return framePacer.droppedFrames(); }

    public void stop() {
        Thread joinTarget;
        Thread joinVideo;
        synchronized (lock) {
            if (!recording) return;
            recording = false;
            state = LifecycleState.FINALIZING;
            joinTarget = writerThread;
            joinVideo = videoThread;
        }
        if (joinTarget != null) {
            try {
                joinTarget.join(1000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        if (joinVideo != null) {
            try {
                joinVideo.join(5000L);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
        synchronized (lock) {
            closeQuietly();
            if (manifestFile != null) {
                try {
                    StudioRecovery.writeManifest(manifestFile, "COMPLETE",
                        Math.max(0L, System.currentTimeMillis() - startMs),
                        queue != null && queue.isIncomplete());
                } catch (IOException ignored) {
                }
            }
            if (activeFile != null) {
                state = LifecycleState.COMPLETE;
                NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio",
                    "Saved " + activeFile.getName(), 3000L);
            } else {
                state = LifecycleState.IDLE;
            }
        }
    }

    private void drainLoop() {
        while (true) {
            BoundedRecordQueue.Record rec = null;
            boolean stillRecording;
            synchronized (lock) {
                stillRecording = recording;
                if (queue != null) rec = queue.poll();
            }
            if (rec == null) {
                if (!stillRecording) break;
                try {
                    Thread.sleep(20L);
                } catch (InterruptedException e) {
                    break;
                }
                continue;
            }
            synchronized (lock) {
                if (fileOut != null) {
                    try {
                        fileOut.writeInt(rec.payload.length);
                        fileOut.write(rec.payload);
                        bytesWritten += 4L + rec.payload.length;
                    } catch (IOException e) {
                        recording = false;
                        break;
                    }
                }
            }
        }
    }

    private void videoDrainLoop() {
        while (recording || (videoQueue != null && !videoQueue.isEmpty())) {
            RawVideoFrame raw = null;
            try {
                if (videoQueue != null) raw = videoQueue.poll(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                break;
            }
            if (raw == null) continue;
            if (usingFfmpeg) {
                OutputStream out = ffmpegStdin;
                if (out != null) {
                    try {
                        out.write(raw.rgb);
                        bytesWritten += raw.rgb.length;
                    } catch (IOException ignored) {
                        ffmpegStdin = null;
                    }
                }
                framePool.release(raw.rgb);
                continue;
            }
            int outW = raw.w;
            int outH = raw.h;
            BufferedImage img = new BufferedImage(outW, outH, BufferedImage.TYPE_INT_RGB);
            int[] pixels = new int[outW * outH];
            for (int y = 0; y < outH; y++) {
                int srcRow = (outH - 1 - y) * outW * 3;
                int dstRow = y * outW;
                for (int x = 0; x < outW; x++) {
                    int idx = srcRow + x * 3;
                    int r = raw.rgb[idx] & 0xFF;
                    int g = raw.rgb[idx + 1] & 0xFF;
                    int b = raw.rgb[idx + 2] & 0xFF;
                    pixels[dstRow + x] = (r << 16) | (g << 8) | b;
                }
            }
            img.setRGB(0, 0, outW, outH, pixels, 0, outW);
            ByteArrayOutputStream baos = new ByteArrayOutputStream(16384);
            try {
                ImageIO.write(img, "jpg", baos);
                byte[] jpg = baos.toByteArray();
                synchronized (lock) {
                    if (videoOut != null) {
                        videoOut.writeLong(raw.timeMs);
                        videoOut.writeInt(jpg.length);
                        videoOut.write(jpg);
                        bytesWritten += 12L + jpg.length;
                    }
                }
            } catch (IOException ignored) {
            }
        }
    }

    private void closeQuietly() {
        if (fileOut != null) {
            try {
                fileOut.flush();
                fileOut.close();
            } catch (IOException ignored) {
            }
            fileOut = null;
        }
        if (videoOut != null) {
            try {
                videoOut.flush();
                videoOut.close();
            } catch (IOException ignored) {
            }
            videoOut = null;
        }
        if (ffmpegStdin != null) {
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
    }
}
