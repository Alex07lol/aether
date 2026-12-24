package dev.aether.fabric.studio;

import dev.aether.fabric.service.NotificationService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.shader.Framebuffer;
import net.minecraft.entity.Entity;
import org.lwjgl.BufferUtils;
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

    private static final long MEMORY_BUDGET_BYTES = 8L * 1024L * 1024L;
    private static final ReplaySession INSTANCE = new ReplaySession();

    private final Object lock = new Object();
    private boolean recording;
    private long startMs;
    private long framesRecorded;
    private long bytesWritten;
    private File activeFile;
    private File activeVideoFile;
    private File manifestFile;
    private BoundedRecordQueue queue;
    private DataOutputStream fileOut;
    private DataOutputStream videoOut;
    private Thread writerThread;
    private Thread videoThread;
    private ArrayBlockingQueue<RawVideoFrame> videoQueue;
    private ByteBuffer videoReadBuf;
    private Framebuffer captureFbo;
    private int captureFboW;
    private int captureFboH;
    private long lastVideoCaptureMs;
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
            activeFile = new File(dir, "replay-" + stamp + ".aetherrec");
            activeVideoFile = new File(dir, "replay-" + stamp + ".aethervid");
            manifestFile = new File(dir, "session-" + stamp);
            queue = new BoundedRecordQueue(MEMORY_BUDGET_BYTES);
            videoQueue = new ArrayBlockingQueue<RawVideoFrame>(16);
            framesRecorded = 0L;
            bytesWritten = 0L;
            lastVideoCaptureMs = 0L;
            startMs = System.currentTimeMillis();
            try {
                fileOut = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(activeFile))));
                fileOut.writeInt(0x41455452); // AETR magic
                fileOut.writeShort(1); // format v1
                videoOut = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(activeVideoFile), 65536));
                videoOut.writeInt(0x41455456); // AETV magic
                videoOut.writeShort(1); // video v1
                StudioRecovery.writeManifest(manifestFile, "RECORDING", 0L, false);
                recording = true;
                writerThread = new Thread(this::drainLoop, "Aether-Studio-Writer");
                writerThread.setDaemon(true);
                writerThread.start();
                videoThread = new Thread(this::videoDrainLoop, "Aether-Studio-Video");
                videoThread.setDaemon(true);
                videoThread.start();
                NotificationService.push(NotificationService.Level.INFO, "Aether Studio", "Recording started", 2500L);
            } catch (IOException e) {
                recording = false;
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

    /** Captures a smooth 30 FPS GPU-downsampled gameplay frame on the OpenGL render thread. */
    public void captureVideoFrame(Minecraft mc) {
        if (!recording || mc == null) return;
        Framebuffer main = mc.getFramebuffer();
        if (main == null || main.framebufferWidth <= 0 || main.framebufferHeight <= 0) return;
        long now = System.currentTimeMillis();
        if (now - lastVideoCaptureMs < 33L) return;
        if (videoQueue == null || videoQueue.remainingCapacity() == 0) return;
        lastVideoCaptureMs = now;

        int srcW = main.framebufferTextureWidth > 0 ? main.framebufferTextureWidth : main.framebufferWidth;
        int srcH = main.framebufferTextureHeight > 0 ? main.framebufferTextureHeight : main.framebufferHeight;
        int capW = Math.min(480, Math.max(160, main.framebufferWidth));
        int capH = Math.max(90, Math.round((float) capW * main.framebufferHeight / Math.max(1, main.framebufferWidth)));

        if (captureFbo == null || captureFboW != capW || captureFboH != capH) {
            if (captureFbo != null) captureFbo.deleteFramebuffer();
            captureFbo = new Framebuffer(capW, capH, false);
            captureFboW = capW;
            captureFboH = capH;
        }

        int needed = capW * capH * 3;
        if (videoReadBuf == null || videoReadBuf.capacity() < needed) {
            videoReadBuf = BufferUtils.createByteBuffer(needed);
        }
        videoReadBuf.clear();

        try {
            GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.framebufferObject);
            GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, captureFbo.framebufferObject);
            GL30.glBlitFramebuffer(0, 0, srcW, srcH, 0, 0, capW, capH,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
            captureFbo.bindFramebuffer(false);
            GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 1);
            GL11.glReadPixels(0, 0, capW, capH, GL11.GL_RGB, GL11.GL_UNSIGNED_BYTE, videoReadBuf);
        } catch (Throwable ignored) {
            main.bindFramebuffer(false);
            return;
        }
        main.bindFramebuffer(false);

        byte[] rgb = new byte[needed];
        videoReadBuf.get(rgb);
        videoQueue.offer(new RawVideoFrame(now - startMs, capW, capH, rgb));
    }

    public void stop() {
        Thread joinTarget;
        Thread joinVideo;
        synchronized (lock) {
            if (!recording) return;
            recording = false;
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
                joinVideo.join(1500L);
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
                NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio",
                    "Saved " + activeFile.getName(), 3000L);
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
    }
}
