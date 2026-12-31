package dev.aether.fabric.studio;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.autoclip.AutoClipConfig;
import dev.aether.fabric.studio.autoclip.PendingHighlightManager;
import dev.aether.fabric.studio.autoclip.SegmentIndex;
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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.Deque;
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
        Runtime.getRuntime().addShutdownHook(new Thread(INSTANCE::shutdown, "Aether-Studio-Shutdown"));
    }

    private final Object lock = new Object();
    private volatile LifecycleState state = LifecycleState.IDLE;
    private boolean recording;
    private volatile Thread finalizer;
    private volatile boolean writeFailed;
    private boolean startAfterBuffer;
    private String pendingDesktop, pendingMic;
    private volatile dev.aether.fabric.studio.audio.RecordingAudio audio;
    private long encodedFrames;

    public String audioStatus() {
        dev.aether.fabric.studio.audio.RecordingAudio current = audio;
        return current == null ? "" : current.status();
    }
    private boolean shuttingDown;
    private long startMs;
    private long framesRecorded;
    private volatile long bytesWritten;
    private boolean hwFlippedVideo;
    private File activeFile;
    private final List<String> highlights = new ArrayList<>();

    public void markHighlight(String label,long eventMs) {
        synchronized(lock) {
            if(recording && eventMs>=startMs && highlights.size()<2048)
                highlights.add((eventMs-startMs)+" "+label);
        }
    }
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
    private PboFramePool framePool = new PboFramePool(VIDEO_POOL_BUDGET_BYTES);
    private FramePacer framePacer = new FramePacer(60);
    private Framebuffer captureFbo;
    private int captureFboW;
    private int captureFboH;
    private int targetHeight = 1080; // 0 = Native, 720, 1080, 1440, 2160
    private int targetFps = 60;      // 15..240
    private volatile int instantReplaySeconds = 60; // 15..300
    private boolean buffering;
    private volatile File bufferDir;
    private File activeGameDir;
    private final Deque<TelemetryEntry> telemetryRing = new ArrayDeque<TelemetryEntry>();
    private final Deque<BufferedJpegFrame> fallbackVideoRing = new ArrayDeque<BufferedJpegFrame>();
    private long fallbackVideoBytes;
    private static final long FALLBACK_RING_BUDGET_BYTES = 96L * 1024L * 1024L;
    private final List<Thread> clipWriters = new ArrayList<Thread>();

    private static final class TelemetryEntry {
        final long timeMs;
        final byte[] payload;
        TelemetryEntry(long timeMs, byte[] payload) {
            this.timeMs = timeMs;
            this.payload = payload;
        }
    }

    private static final class BufferedJpegFrame {
        final long timeMs;
        final byte[] jpg;
        BufferedJpegFrame(long timeMs, byte[] jpg) {
            this.timeMs = timeMs;
            this.jpg = jpg;
        }
    }

    private static final class RawVideoFrame {
        final long timeMs;
        final int w;
        final int h;
        final byte[] rgb;
        final int repeatCount;
        RawVideoFrame(long timeMs, int w, int h, byte[] rgb, int repeatCount) {
            this.timeMs = timeMs;
            this.w = w;
            this.h = h;
            this.rgb = rgb;
            this.repeatCount = Math.max(1, repeatCount);
        }
    }

    private ReplaySession() {}

    static int queueCapacity(int width, int height, long budgetBytes) {
        // Reserve one BGRA frame for the encoder. Always allow a single queued frame.
        long bytes = 4L * Math.max(1, width) * Math.max(1, height);
        return (int) Math.max(1L, Math.min(16L, budgetBytes / bytes - 1L));
    }

    public static ReplaySession instance() {
        return INSTANCE;
    }

    public File bufferDirectory() {
        synchronized (lock) {
            return (recording || buffering) && usingFfmpeg ? bufferDir : null;
        }
    }

    public boolean isRecording() {
        synchronized (lock) {
            return recording;
        }
    }

    public boolean isBuffering() {
        synchronized (lock) {
            return buffering;
        }
    }

    /** JPEG fallback supports manual replay only, never AutoClip segment export. */
    public boolean isJpegBuffer() {
        synchronized (lock) {
            return buffering && !usingFfmpeg;
        }
    }

    public boolean isCapturingVideo() {
        synchronized (lock) {
            return recording || buffering;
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

    private int prepareCapture(File dir, boolean replay) {
        AutoClipConfig cfg = AutoClipConfig.instance();
        boolean auto = cfg.enabled && (cfg.tempDiskBuffer || replay);
        long bytes = auto ? (long) cfg.memoryLimitMb << 20 : VIDEO_POOL_BUDGET_BYTES;
        framePool = new PboFramePool(bytes);
        bufferDir = null;
        // One encoder for the entire recording. Reserve the tee at startup so
        // enabling AutoClip later never requires interrupting the MP4 writer.
        if (replay || cfg.tempDiskBuffer) {
            bufferDir = new File(dir, ".buffer");
            cleanBufferDir(bufferDir);
            bufferDir.mkdirs();
        }
        return queueCapacity(activeCapW, activeCapH, bytes);
    }

    private volatile boolean manualReplay;

    public void setManualReplay(boolean enabled) {
        manualReplay = enabled;
    }

    private int segmentSeconds() {
        AutoClipConfig cfg = AutoClipConfig.instance();
        int seconds = manualReplay || isRecording() ? instantReplaySeconds : 0;
        if (cfg.enabled) seconds = Math.max(seconds, Math.min(cfg.maxRetainedSec, cfg.replayBufferSec));
        return seconds;
    }

    public int targetHeight() { return targetHeight; }
    public int targetFps() { return targetFps; }
    public int instantReplaySeconds() { return instantReplaySeconds; }

    public void setTargetFps(int fps) {
        this.targetFps = Math.max(15, Math.min(240, fps));
        syncStudioSetting("recordingFps", this.targetFps);
    }

    public void setInstantReplaySeconds(int seconds) {
        this.instantReplaySeconds = Math.max(15, Math.min(300, seconds));
        syncStudioSetting("instantReplaySeconds", this.instantReplaySeconds);
    }

    public void cycleInstantReplaySeconds() {
        int[] presets = { 15, 30, 45, 60, 90, 120, 180, 300 };
        for (int p : presets) {
            if (p > instantReplaySeconds) {
                setInstantReplaySeconds(p);
                return;
            }
        }
        setInstantReplaySeconds(presets[0]);
    }

    private static void syncStudioSetting(String id, int value) {
        dev.aether.module.AbstractModule mod = dev.aether.module.AbstractModule.getModule(
            dev.aether.module.impl.interface_.AetherStudioModule.ID);
        if (mod != null) {
            mod.setNumberValue(id, value);
        }
    }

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
        int[] presets = { 30, 60, 90, 120, 144, 165, 240 };
        for (int p : presets) {
            if (p > targetFps) {
                setTargetFps(p);
                return;
            }
        }
        setTargetFps(presets[0]);
    }

    public static List<File> listRecordings(File gameDir) {
        File dir = replaysDir(gameDir);
        File[] files = dir.listFiles();
        if (files == null || files.length == 0) return Collections.emptyList();
        List<File> out = new ArrayList<File>();
        File saving = (INSTANCE.isRecording() || INSTANCE.state == LifecycleState.STARTING || INSTANCE.state == LifecycleState.FINALIZING) ? INSTANCE.activeFile() : null;
        for (File f : files) {
            if (!f.equals(saving) && f.isFile() && f.getName().endsWith(".aetherrec")) {
                out.add(f);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.lastModified(), a.lastModified()));
        return out;
    }

    public void start(Minecraft mc) {
        start(mc, dev.aether.fabric.studio.audio.RecordingAudio.defaultOutput(), null);
    }

    public void start(Minecraft mc, String desktop, String microphone) {
        synchronized (lock) {
            if (recording || shuttingDown || state == LifecycleState.FINALIZING) return;
            if (buffering) {
                pendingDesktop = desktop;
                pendingMic = microphone;
                startAfterBuffer = true;
                stopBuffer();
                return;
            }
            startAfterBuffer = false;
            pendingDesktop = pendingMic = null;
            encodedFrames = 0;
            captureErrorLogged = false;
            writeFailed = false;
            File gameDir = mc != null ? mc.mcDataDir : new File(".");
            activeGameDir = gameDir;
            File dir = replaysDir(gameDir);
            String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date());
            state = LifecycleState.STARTING;
            highlights.clear();
            activeFile = new File(dir, "replay-" + stamp + ".aetherrec");
            activeVideoFile = new File(dir, "replay-" + stamp + ".aethervid");
            activeMp4File = new File(dir, "replay-" + stamp + ".mp4");
            manifestFile = new File(dir, "session-" + stamp);
            queue = new BoundedRecordQueue(MEMORY_BUDGET_BYTES);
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

                int capacity = prepareCapture(dir, false);
                String ffmpeg = StudioExporter.findFfmpeg(gameDir);
                if (ffmpeg != null) {
                    hwFlippedVideo = supportsFboBlit();
                    EncoderRegistry.EncoderInfo enc = EncoderRegistry.preferredH264(ffmpeg);
                    List<String> cmd = new ArrayList<String>();
                    cmd.add(ffmpeg);
                    cmd.add("-y");
                    cmd.add("-loglevel"); cmd.add("error");
                    cmd.add("-f"); cmd.add("rawvideo");
                    cmd.add("-pix_fmt"); cmd.add("bgra");
                    cmd.add("-s"); cmd.add(activeCapW + "x" + activeCapH);
                    cmd.add("-r"); cmd.add(Integer.toString(activeFps));
                    cmd.add("-i"); cmd.add("-");
                    if (!hwFlippedVideo) {
                        cmd.add("-vf"); cmd.add("vflip");
                    }
                    appendLiveEncoderFlags(cmd, enc.id, 16, 18);
                    cmd.add("-pix_fmt"); cmd.add("yuv420p");
                    if (bufferDir != null) {
                        SegmentIndex.appendOutput(cmd, activeFps, SegmentIndex.MAX_SECONDS, activeMp4File.getName());
                    } else {
                        cmd.add("-movflags"); cmd.add("+faststart");
                        cmd.add(activeMp4File.getAbsolutePath());
                    }
                    ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir);
                    pb.redirectErrorStream(true);
                    ffmpegProcess = pb.start();
                    StudioExporter.drainAsync(ffmpegProcess);
                    ffmpegStdin = new BufferedOutputStream(ffmpegProcess.getOutputStream(), 4 * 1024 * 1024);
                    usingFfmpeg = true;
                } else {
                    videoOut = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(activeVideoFile), 65536));
                    videoOut.writeInt(0x41455456); // AETV magic
                    videoOut.writeShort(1); // video v1
                }

                StudioRecovery.writeManifest(manifestFile, "RECORDING", 0L, false);
                startMs = System.currentTimeMillis();
                framePacer.reset(System.nanoTime());
                if (desktop != null || microphone != null) {
                    if (usingFfmpeg) audio = new dev.aether.fabric.studio.audio.RecordingAudio(
                            ffmpeg, activeMp4File, desktop, microphone);
                    else NotificationService.push(NotificationService.Level.WARNING, "Studio Audio",
                            "FFmpeg unavailable. Recording without audio.", 4000L);
                }
                recording = true;
                state = LifecycleState.RECORDING;
                writerThread = new Thread(this::drainLoop, "Aether-Studio-Writer");
                writerThread.setDaemon(true);
                writerThread.start();
                videoQueue = new ArrayBlockingQueue<RawVideoFrame>(usingFfmpeg ? capacity : 16);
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

    public void startBuffer(Minecraft mc) {
        startBuffer(mc, false);
    }

    public void startBuffer(Minecraft mc, boolean autoClipOnly) {
        synchronized (lock) {
            if (recording || buffering || shuttingDown || startAfterBuffer || state == LifecycleState.FINALIZING) return;
            writeFailed = false;
            File gameDir = mc != null ? mc.mcDataDir : new File(".");
            activeGameDir = gameDir;
            File dir = replaysDir(gameDir);
            telemetryRing.clear();
            fallbackVideoRing.clear();
            fallbackVideoBytes = 0L;
            framesRecorded = 0L;
            bytesWritten = 0L;
            activeFps = targetFps;
            framePacer = new FramePacer(activeFps);
            framePacer.reset(System.nanoTime());
            usingFfmpeg = false;
            startMs = System.currentTimeMillis();

            int fbW = mc != null && mc.displayWidth > 0 ? mc.displayWidth : 1920;
            int fbH = mc != null && mc.displayHeight > 0 ? mc.displayHeight : 1080;
            int desiredH = targetHeight <= 0 ? fbH : targetHeight;
            int desiredW = Math.round((float) desiredH * fbW / Math.max(1, fbH));
            activeCapW = Math.max(2, desiredW & ~1);
            activeCapH = Math.max(2, desiredH & ~1);

            try {
                String ffmpeg = StudioExporter.findFfmpeg(gameDir);
                // AutoClip exports TS segments only. JPEG fallback would waste CPU and RAM.
                int capacity = prepareCapture(dir, true);
                if (autoClipOnly && ffmpeg == null) {
                    state = LifecycleState.FAILED;
                    NotificationService.push(NotificationService.Level.WARNING, "AutoClip",
                        "FFmpeg required. Install it and toggle AutoClip to retry.", 4000L);
                    return;
                }
                if (ffmpeg != null) {
                    hwFlippedVideo = supportsFboBlit();
                    EncoderRegistry.EncoderInfo enc = EncoderRegistry.preferredH264(ffmpeg);
                    List<String> cmd = new ArrayList<String>();
                    cmd.add(ffmpeg);
                    cmd.add("-y");
                    cmd.add("-loglevel"); cmd.add("error");
                    cmd.add("-f"); cmd.add("rawvideo");
                    cmd.add("-pix_fmt"); cmd.add("bgra");
                    cmd.add("-s"); cmd.add(activeCapW + "x" + activeCapH);
                    cmd.add("-r"); cmd.add(Integer.toString(activeFps));
                    cmd.add("-i"); cmd.add("-");
                    if (!hwFlippedVideo) {
                        cmd.add("-vf"); cmd.add("vflip");
                    }
                    appendLiveEncoderFlags(cmd, enc.id, 18, 19);
                    cmd.add("-pix_fmt"); cmd.add("yuv420p");
                    SegmentIndex.appendOutput(cmd, activeFps, SegmentIndex.MAX_SECONDS, null);
                    ProcessBuilder pb = new ProcessBuilder(cmd).directory(dir);
                    pb.redirectErrorStream(true);
                    ffmpegProcess = pb.start();
                    StudioExporter.drainAsync(ffmpegProcess);
                    ffmpegStdin = new BufferedOutputStream(ffmpegProcess.getOutputStream(), 4 * 1024 * 1024);
                    usingFfmpeg = true;
                }
                startMs = System.currentTimeMillis();
                framePacer.reset(System.nanoTime());
                buffering = true;
                state = LifecycleState.RECORDING;
                videoQueue = new ArrayBlockingQueue<RawVideoFrame>(usingFfmpeg ? capacity : 16);
                videoThread = new Thread(this::videoDrainLoop, "Aether-Studio-BufferVideo");
                videoThread.setDaemon(true);
                videoThread.start();
                if (!autoClipOnly) {
                    NotificationService.push(NotificationService.Level.INFO, "Aether Studio",
                        "Replay Buffer ON (" + instantReplaySeconds + "s @ " + activeFps + "fps)", 2500L);
                }
            } catch (IOException e) {
                buffering = false;
                state = LifecycleState.FAILED;
                closeQuietly();
                NotificationService.push(NotificationService.Level.ERROR, "Aether Studio",
                    "Failed to start replay buffer", 3000L);
            }
        }
    }

    public void stopBuffer() {
        finish(true, true);
    }

    public void saveInstantClip(Minecraft mc) {
        final int windowSec = instantReplaySeconds;
        final long now = System.currentTimeMillis();
        final long cutoffMs = now - windowSec * 1000L;
        final File gameDir = mc != null && mc.mcDataDir != null ? mc.mcDataDir
            : (activeGameDir != null ? activeGameDir : new File("."));
        final File dir = replaysDir(gameDir);
        final String stamp = new SimpleDateFormat("yyyyMMdd-HHmmss-SSS", Locale.ROOT).format(new Date(now));

        final List<TelemetryEntry> telemetrySnapshot;
        final List<BufferedJpegFrame> fallbackSnapshot;
        final boolean wasBuffering;
        final boolean hadFfmpeg;
        final File bufDirSnapshot;
        synchronized (lock) {
            if (!buffering && !recording) {
                NotificationService.push(NotificationService.Level.WARNING, "Aether Studio",
                    "Enable Replay Buffer or start recording first", 2500L);
                return;
            }
            wasBuffering = buffering;
            hadFfmpeg = usingFfmpeg;
            bufDirSnapshot = bufferDir;
            telemetrySnapshot = new ArrayList<TelemetryEntry>();
            for (TelemetryEntry e : telemetryRing) {
                if (e.timeMs >= cutoffMs) telemetrySnapshot.add(e);
            }
            fallbackSnapshot = new ArrayList<BufferedJpegFrame>();
            if (wasBuffering && !hadFfmpeg) {
                long relCutoff = (now - startMs) - windowSec * 1000L;
                for (BufferedJpegFrame f : fallbackVideoRing) {
                    if (f.timeMs >= relCutoff) fallbackSnapshot.add(f);
                }
            }
        }

        Thread saver = new Thread(() -> {
            File outRec = new File(dir, "clip-" + stamp + ".aetherrec");
            File outMp4 = new File(dir, "clip-" + stamp + ".mp4");
            File outVid = new File(dir, "clip-" + stamp + ".aethervid");
            try (DataOutputStream dos = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(new FileOutputStream(outRec))))) {
                dos.writeInt(0x41455452);
                dos.writeShort(1);
                for (TelemetryEntry e : telemetrySnapshot) {
                    dos.writeInt(e.payload.length);
                    dos.write(e.payload);
                }
            } catch (IOException ignored) {
            }

            boolean videoSaved = false;
            if (hadFfmpeg && bufDirSnapshot != null && bufDirSnapshot.isDirectory()) {
                String ffmpeg = StudioExporter.findFfmpeg(gameDir);
                if (ffmpeg != null) {
                    List<File> chosen = new ArrayList<File>();
                    for (SegmentIndex segment : SegmentIndex.read(bufDirSnapshot)) {
                        if (segment.endMs >= cutoffMs && segment.startMs <= now) chosen.add(segment.file);
                    }
                    if (!chosen.isEmpty()) {
                        File listFile = new File(bufDirSnapshot, "concat-" + stamp + ".txt");
                        try {
                            StringBuilder sb = new StringBuilder();
                            for (File s : chosen) {
                                sb.append("file '").append(s.getAbsolutePath().replace("'", "'\\''")).append("'\n");
                            }
                            Files.write(listFile.toPath(), sb.toString().getBytes(StandardCharsets.UTF_8));
                            ProcessBuilder pb = new ProcessBuilder(
                                ffmpeg, "-y", "-loglevel", "error",
                                "-f", "concat", "-safe", "0", "-i", listFile.getAbsolutePath(),
                                "-c", "copy", "-movflags", "+faststart", outMp4.getAbsolutePath());
                            pb.redirectErrorStream(true);
                            Process p = pb.start();
                            try {
                                StudioExporter.drainAsync(p);
                                videoSaved = p.waitFor(30, TimeUnit.SECONDS) && p.exitValue() == 0
                                    && outMp4.isFile() && outMp4.length() > 0L;
                            } finally {
                                if (p.isAlive()) p.destroyForcibly();
                            }
                        } catch (Exception ignored) {
                        } finally {
                            listFile.delete();
                        }
                    }
                }
            } else if (!fallbackSnapshot.isEmpty()) {
                try (DataOutputStream vdos = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(outVid), 65536))) {
                    vdos.writeInt(0x41455456);
                    vdos.writeShort(1);
                    long base = fallbackSnapshot.get(0).timeMs;
                    for (BufferedJpegFrame f : fallbackSnapshot) {
                        vdos.writeLong(Math.max(0L, f.timeMs - base));
                        vdos.writeInt(f.jpg.length);
                        vdos.write(f.jpg);
                    }
                    videoSaved = true;
                } catch (IOException ignored) {
                }
            }

            String savedName = videoSaved && outMp4.isFile() ? outMp4.getName() : outRec.getName();
            NotificationService.push(NotificationService.Level.SUCCESS, "Aether Studio",
                "Saved " + windowSec + "s clip: " + savedName, 3000L);
        }, "Aether-Clip-Saver");
        saver.setDaemon(true);
        synchronized (lock) {
            if (wasBuffering ? !buffering : !recording) return;
            clipWriters.removeIf(thread -> !thread.isAlive());
            clipWriters.add(saver);
            saver.start();
        }
    }

    private static void cleanBufferDir(File dir) {
        if (dir == null || !dir.isDirectory()) return;
        File[] files = dir.listFiles();
        if (files == null) return;
        for (File f : files) {
            if (f.isFile()) f.delete();
        }
    }

    public void tick(Minecraft mc) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            startAfterBuffer = false;
            pendingDesktop = pendingMic = null;
        } else if (startAfterBuffer && state != LifecycleState.FINALIZING) {
            startAfterBuffer = false;
            start(mc, pendingDesktop, pendingMic);
        }
        if (writeFailed && isCapturingVideo()) {
            finish(isBuffering(), true);
            return;
        }
        if (mc == null || mc.thePlayer == null || mc.theWorld == null) {
            if (isRecording()) stop();
            if (isBuffering()) stopBuffer();
            return;
        }
        if (!isCapturingVideo()) return;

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
                if (recording || buffering) {
                    telemetryRing.addLast(new TelemetryEntry(now, payload));
                    long telCutoff = now - Math.max(305L, instantReplaySeconds + 5L) * 1000L;
                    while (!telemetryRing.isEmpty() && telemetryRing.peekFirst().timeMs < telCutoff) {
                        telemetryRing.pollFirst();
                    }
                    }
                if (recording && queue != null) {
                    if (queue.offer(new BoundedRecordQueue.Record(BoundedRecordQueue.Priority.ESSENTIAL, now, payload))) {
                        framesRecorded++;
                    }
                }
            }
        } catch (IOException ignored) {
            // Skip malformed frame without stalling gameplay
        }
    }

    /** Captures a high-resolution (1080p/1440p/2160p/Native) frame using async PBO readback & monotonic pacing. */
    private boolean captureErrorLogged;
    public void captureVideoFrame(Minecraft mc) {
        if (!isCapturingVideo() || mc == null) return;
        Framebuffer main = mc.getFramebuffer();
        if (main == null || main.framebufferWidth <= 0 || main.framebufferHeight <= 0) return;
        int due = framePacer.framesDue(System.nanoTime());
        if (due <= 0) return;
        if (videoQueue == null || videoQueue.remainingCapacity() == 0) {
            for (int i = 0; i < due; i++) framePacer.recordDrop();
            return;
        }

        int srcW = main.framebufferTextureWidth > 0 ? main.framebufferTextureWidth : main.framebufferWidth;
        int srcH = main.framebufferTextureHeight > 0 ? main.framebufferTextureHeight : main.framebufferHeight;
        int capW = usingFfmpeg ? activeCapW : Math.min(640, Math.max(160, main.framebufferWidth));
        int capH = usingFfmpeg ? activeCapH
            : Math.max(90, Math.round((float) capW * main.framebufferHeight / Math.max(1, main.framebufferWidth)));

        byte[] rgb = null;
        try {
            boolean bgra = usingFfmpeg;
            boolean flipOnGpu = bgra && hwFlippedVideo;
            if (!flipOnGpu && capW == srcW && capH == srcH) {
                main.bindFramebuffer(false);
                rgb = framePool.captureBoundFramebuffer(capW, capH, bgra);
            } else {
                if (captureFbo == null || captureFboW != capW || captureFboH != capH) {
                    if (captureFbo != null) captureFbo.deleteFramebuffer();
                    captureFbo = new Framebuffer(capW, capH, false);
                    captureFboW = capW;
                    captureFboH = capH;
                }
                GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.framebufferObject);
                GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, captureFbo.framebufferObject);
                int sy0 = flipOnGpu ? srcH : 0;
                int sy1 = flipOnGpu ? 0 : srcH;
                int filter = (capW == srcW && capH == srcH) ? GL11.GL_NEAREST : GL11.GL_LINEAR;
                GL30.glBlitFramebuffer(0, sy0, srcW, sy1, 0, 0, capW, capH,
                    GL11.GL_COLOR_BUFFER_BIT, filter);
                captureFbo.bindFramebuffer(false);
                rgb = framePool.captureBoundFramebuffer(capW, capH, bgra);
                main.bindFramebuffer(false);
            }
        } catch (RuntimeException | LinkageError error) {
            if (!captureErrorLogged) {
                captureErrorLogged = true;
                System.err.println("[Aether] Studio frame capture failed");
                error.printStackTrace();
            }
            framePacer.recordDrop();
            main.bindFramebuffer(false);
            return;
        }
        if (rgb == null) {
            if (framePool.captureDropped()) {
                for (int i = 0; i < due; i++) framePacer.recordDrop();
            }
            return;
        }
        long ts = System.currentTimeMillis() - startMs;
        int repeats = usingFfmpeg ? Math.min(4, due) : 1;
        if (!videoQueue.offer(new RawVideoFrame(ts, capW, capH, rgb, repeats))) {
            framePool.release(rgb);
            for (int i = 0; i < due; i++) framePacer.recordDrop();
        } else {
            for (int i = repeats; i < due; i++) framePacer.recordDrop();
        }
    }

    public LifecycleState state() { return state; }
    public long droppedFrames() { return framePacer.droppedFrames(); }

    public void stop() {
        finish(false, true);
    }

    // The shutdown hook has no current GL context. Normal stops run on the client thread.
    private void shutdown() {
        synchronized (lock) {
            shuttingDown = true;
            finish(buffering, false);
        }
        Thread worker = finalizer;
        if (worker != null) {
            try {
                worker.join(22000L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void finish(boolean buffer, boolean releaseGl) {
        synchronized (lock) {
            if (buffer ? !buffering : !recording) return;
            recording = buffering = false;
            if (audio != null) audio.stop();
            state = LifecycleState.FINALIZING;
            long elapsed = Math.max(0L, System.currentTimeMillis() - startMs);
            // Drop GL objects here. The encoder owns only CPU arrays and can finish independently.
            if (releaseGl) {
                try {
                    framePool.dispose();
                    if (captureFbo != null) captureFbo.deleteFramebuffer();
                } catch (RuntimeException error) {
                    System.err.println("[Aether] Capture cleanup failed: " + error);
                } finally {
                    captureFbo = null;
                }
            }
            finalizer = new Thread(() -> finalizeCapture(buffer, elapsed), "Aether-Studio-Finalize");
            finalizer.setDaemon(true);
            finalizer.start();
        }
    }

    private void finalizeCapture(boolean buffer, long elapsed) {
        // No new session can start until the previous workers release their streams.
        // Never hold lock while joining or waiting on a pipe.
        try {
            if (writerThread != null) writerThread.join();
            // A clip may still be reading segments in .buffer when the user stops.
            if (videoThread != null) {
                videoThread.join(5000L);
                if (videoThread.isAlive() && ffmpegProcess != null) {
                    writeFailed = true;
                    ffmpegProcess.destroyForcibly();
                }
                videoThread.join();
            }
            if (bufferDir != null || buffer) {
                Thread[] pending;
                synchronized (lock) { pending = clipWriters.toArray(new Thread[0]); }
                for (Thread saver : pending) saver.join();
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            // Keep ownership with this session until both workers exit.
            Thread retry = new Thread(() -> finalizeCapture(buffer, elapsed), "Aether-Studio-Finalize-Retry");
            retry.setDaemon(true);
            finalizer = retry;
            retry.start();
            return;
        }
        closeQuietly();
        boolean emptyVideo = !buffer && encodedFrames == 0;
        if (emptyVideo) writeFailed = true;
        if (audio != null) {
            audio.finish(!writeFailed, encodedFrames, activeFps);
            audio = null;
        }
        framePool.clearBuffers();
        if (bufferDir != null) {
            PendingHighlightManager.instance().segmentBuffer().finishSession(bufferDir);
            cleanBufferDir(bufferDir);
            bufferDir = null;
        }
        if (!buffer && !highlights.isEmpty() && activeFile!=null) {
            try {
                Files.write(new File(activeFile.getPath()+".events").toPath(),highlights,StandardCharsets.UTF_8);
            } catch(IOException e){
                NotificationService.push(NotificationService.Level.WARNING,"Aether Studio","Highlight markers could not be saved",3000);
            }
        }
        if (!buffer && manifestFile != null) {
            try {
                StudioRecovery.writeManifest(manifestFile, writeFailed ? "FAILED" : "COMPLETE",
                        elapsed, writeFailed || (queue != null && queue.isIncomplete()));
            } catch (IOException error) {
                writeFailed = true;
            }
        }
        synchronized (lock) {
            writerThread = videoThread = null;
            clipWriters.removeIf(thread -> !thread.isAlive());
            queue = null;
            videoQueue = null;
            telemetryRing.clear();
            fallbackVideoRing.clear();
            fallbackVideoBytes = 0L;
            if (writeFailed) {
                state = LifecycleState.FAILED;
                NotificationService.push(NotificationService.Level.ERROR, "Aether Studio",
                        emptyVideo ? "No video frames captured" : "Recording could not be finalized cleanly", 3000L);
            } else if (buffer) {
                state = LifecycleState.IDLE;
            } else {
                state = LifecycleState.COMPLETE;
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
            try {
                fileOut.writeInt(rec.payload.length);
                fileOut.write(rec.payload);
                bytesWritten += 4L + rec.payload.length;
            } catch (IOException e) {
                writeFailed = true;
                break;
            }
        }
    }

    private void videoDrainLoop() {
        long nextTrim = 0;
        while (isCapturingVideo() || (videoQueue != null && !videoQueue.isEmpty())) {
            RawVideoFrame raw = null;
            try {
                if (videoQueue != null) raw = videoQueue.poll(50, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                break;
            }
            if (raw == null) continue;
            if (usingFfmpeg) {
                // FFmpeg fixes its wrap count at launch. Trim only closed segments
                // off the game thread, allowing the requested window to grow live.
                if (bufferDir != null && raw.timeMs >= nextTrim) {
                    nextTrim = raw.timeMs + 2000L;
                    SegmentIndex.trim(bufferDir, segmentSeconds());
                }
                OutputStream out = ffmpegStdin;
                if (out != null) {
                    try {
                        for (int r = 0; r < raw.repeatCount; r++) {
                            out.write(raw.rgb);
                            encodedFrames++;
                            bytesWritten += raw.rgb.length;
                        }
                    } catch (IOException ignored) {
                        writeFailed = true;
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
            framePool.release(raw.rgb);
            img.setRGB(0, 0, outW, outH, pixels, 0, outW);
            ByteArrayOutputStream baos = new ByteArrayOutputStream(16384);
            try {
                ImageIO.write(img, "jpg", baos);
                byte[] jpg = baos.toByteArray();
                synchronized (lock) {
                    if (buffering) {
                        fallbackVideoRing.addLast(new BufferedJpegFrame(raw.timeMs, jpg));
                        fallbackVideoBytes += jpg.length;
                        long relCutoff = raw.timeMs - instantReplaySeconds * 1000L;
                        while (!fallbackVideoRing.isEmpty()
                            && (fallbackVideoRing.peekFirst().timeMs < relCutoff || fallbackVideoBytes > FALLBACK_RING_BUDGET_BYTES)) {
                            BufferedJpegFrame evicted = fallbackVideoRing.pollFirst();
                            if (evicted != null) fallbackVideoBytes -= evicted.jpg.length;
                        }
                    }
                }
                if (videoOut != null) {
                    videoOut.writeLong(raw.timeMs);
                    videoOut.writeInt(jpg.length);
                    videoOut.write(jpg);
                    encodedFrames++;
                    synchronized (lock) { bytesWritten += 12L + jpg.length; }
                }
            } catch (IOException ignored) {
                writeFailed = true;
            }
        }
    }

    private static boolean supportsFboBlit() {
        if (!dev.aether.fabric.AetherFabricClient.isGlRendering()) return true;
        try {
            return org.lwjgl.opengl.GLContext.getCapabilities().OpenGL30;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void appendLiveEncoderFlags(List<String> cmd, String encId, int x264Crf, int hwCq) {
        cmd.add("-c:v"); cmd.add(encId);
        if ("libx264".equals(encId)) {
            cmd.add("-preset"); cmd.add("ultrafast");
            cmd.add("-tune"); cmd.add("zerolatency");
            cmd.add("-crf"); cmd.add(Integer.toString(x264Crf));
            cmd.add("-threads"); cmd.add("0");
        } else if (encId.contains("nvenc")) {
            cmd.add("-preset"); cmd.add("p2");
            cmd.add("-rc"); cmd.add("vbr");
            cmd.add("-cq"); cmd.add(Integer.toString(hwCq));
            cmd.add("-bf"); cmd.add("0");
        } else if (encId.contains("amf")) {
            cmd.add("-quality"); cmd.add("speed");
            cmd.add("-rc"); cmd.add("cqp");
            cmd.add("-qp_i"); cmd.add(Integer.toString(hwCq));
            cmd.add("-qp_p"); cmd.add(Integer.toString(hwCq));
            cmd.add("-bf"); cmd.add("0");
        } else if (encId.contains("qsv")) {
            cmd.add("-preset"); cmd.add("veryfast");
            cmd.add("-global_quality"); cmd.add(Integer.toString(hwCq));
            cmd.add("-bf"); cmd.add("0");
        }
    }

    private void closeQuietly() {
        if (fileOut != null) {
            try {
                fileOut.flush();
                fileOut.close();
            } catch (IOException ignored) {
                writeFailed = true;
            }
            fileOut = null;
        }
        if (videoOut != null) {
            try {
                videoOut.flush();
                videoOut.close();
            } catch (IOException ignored) {
                writeFailed = true;
            }
            videoOut = null;
        }
        if (ffmpegStdin != null) {
            try {
                ffmpegStdin.flush();
                ffmpegStdin.close();
            } catch (IOException ignored) {
                writeFailed = true;
            }
            ffmpegStdin = null;
        }
        if (ffmpegProcess != null) {
            try {
                if (!ffmpegProcess.waitFor(15, TimeUnit.SECONDS) || ffmpegProcess.exitValue() != 0) {
                    writeFailed = true;
                }
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
            if (ffmpegProcess.isAlive()) {
                ffmpegProcess.destroyForcibly();
            }
            ffmpegProcess = null;
        }
    }
}
