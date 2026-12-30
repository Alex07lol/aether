package dev.aether.fabric.studio;

import dev.aether.fabric.studio.preview.BoundedPreviewCache;

import java.awt.image.BufferedImage;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.zip.GZIPInputStream;

/**
 * Loads {@code .aetherrec} files, manages timeline scrubbing/playback, and stores
 * camera keyframes interpolated with {@link CameraPathMath}.
 */
public final class ReplayPlayer {

    public static final class EntitySample {
        public final int id;
        public final float x, y, z, yaw;

        public EntitySample(int id, float x, float y, float z, float yaw) {
            this.id = id;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
        }
    }

    public static final class Frame {
        public final long timeMs;
        public final double x, y, z;
        public final float yaw, pitch;
        public final long worldTime;
        public final List<EntitySample> entities;

        public Frame(long timeMs, double x, double y, double z, float yaw, float pitch,
                     long worldTime, List<EntitySample> entities) {
            this.timeMs = timeMs;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.worldTime = worldTime;
            this.entities = entities;
        }
    }

    public static final class VideoFrame {
        public final long timeMs;
        public final byte[] jpegBytes;

        public VideoFrame(long timeMs, byte[] jpegBytes) {
            this.timeMs = timeMs;
            this.jpegBytes = jpegBytes;
        }
    }

    private static final ReplayPlayer INSTANCE = new ReplayPlayer();

    private File loadedFile;
    private List<Frame> frames = Collections.emptyList();
    private List<VideoFrame> videoFrames = Collections.emptyList();
    private final BoundedPreviewCache previewCache = new BoundedPreviewCache();
    private final dev.aether.fabric.studio.audio.AudioPreviewPlayer audioPreview = new dev.aether.fabric.studio.audio.AudioPreviewPlayer();
    private volatile Process previewProc;
    private final List<CameraPathMath.Keyframe> keyframes = new ArrayList<CameraPathMath.Keyframe>();
    private CameraPathMath.Curve curve = CameraPathMath.Curve.SMOOTHSTEP;
    private boolean playing;
    private float speed = 1.0F;
    private dev.aether.fabric.studio.timeline.TimelineProject preview;
    public synchronized void previewTimeline(dev.aether.fabric.studio.timeline.TimelineProject project) {
        preview = project;
    }
    private long playheadMs;
    private long lastTickMs;
    private String lastError;

    private ReplayPlayer() {}

    public static ReplayPlayer instance() {
        return INSTANCE;
    }

    public synchronized boolean load(File file) {
        lastError = null;
        preview = null;
        playing = false;
        playheadMs = 0L;
        keyframes.clear();
        if (file == null || !file.isFile()) {
            stopPreviewDecoder();
            videoFrames=Collections.emptyList();
            previewCache.resetForNewRecording();
            frames = Collections.emptyList();
            loadedFile = null;
            lastError = "File not found";
            return false;
        }
        List<Frame> parsed = new ArrayList<Frame>();
        try (DataInputStream in = new DataInputStream(
                new BufferedInputStream(new GZIPInputStream(new FileInputStream(file))))) {
            int magic = in.readInt();
            if (magic != 0x41455452) {
                lastError = "Invalid replay header";
                return false;
            }
            in.readShort(); // format version
            while (true) {
                int len;
                try {
                    len = in.readInt();
                } catch (EOFException eof) {
                    break;
                }
                if (len <= 0 || len > 1024 * 1024) break;
                byte[] payload = new byte[len];
                try {
                    in.readFully(payload);
                } catch (EOFException eof) {
                    break;
                }
                Frame f = parseFrame(payload);
                if (f != null) parsed.add(f);
            }
        } catch (EOFException ignored) {
            // Partial gzip stream: keep frames parsed so far
        } catch (IOException e) {
            lastError = e.getMessage();
            if (parsed.isEmpty()) {
                frames = Collections.emptyList();
                loadedFile = null;
                return false;
            }
        }
        this.frames = parsed;
        this.loadedFile = file;
        stopPreviewDecoder();
        previewCache.resetForNewRecording();
        File vid = ReplaySession.videoFileFor(file);
        if (vid != null && vid.isFile()) {
            this.videoFrames = loadVideoFrames(vid);
            audioPreview.load(file.getParentFile() != null ? file.getParentFile().getParentFile() : null, null);
        } else {
            File mp4 = ReplaySession.mp4FileFor(file);
            if (mp4 != null && mp4.isFile()) {
                List<VideoFrame> liveList = new CopyOnWriteArrayList<VideoFrame>();
                this.videoFrames = liveList;
                startMp4PreviewDecoder(mp4, liveList);
                audioPreview.load(file.getParentFile() != null ? file.getParentFile().getParentFile() : null, mp4);
            } else {
                this.videoFrames = Collections.emptyList();
                audioPreview.load(null, null);
            }
        }
        return !parsed.isEmpty();
    }

    private void stopPreviewDecoder() {
        audioPreview.stop();
        Process p = previewProc;
        previewProc = null;
        if (p != null) {
            p.destroyForcibly();
        }
    }

    public synchronized void stopAudioPreview() {
        playing = false;
        audioPreview.stop();
    }

    private void startMp4PreviewDecoder(File mp4File, List<VideoFrame> target) {
        String ffmpeg = StudioExporter.findFfmpeg(null);
        if (ffmpeg == null) return;
        Thread t = new Thread(() -> {
            Process proc = null;
            try {
                proc = new ProcessBuilder(
                    ffmpeg, "-v", "error",
                    "-i", mp4File.getAbsolutePath(),
                    "-vf", "scale=854:-1,fps=30",
                    "-f", "image2pipe",
                    "-vcodec", "mjpeg",
                    "-q:v", "4",
                    "-"
                ).start();
                previewProc = proc;
                InputStream in = new BufferedInputStream(proc.getInputStream(), 65536);
                ByteArrayOutputStream frameBuf = new ByteArrayOutputStream(32768);
                int prev = -1;
                boolean inFrame = false;
                int idx = 0;
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) != -1) {
                    if (previewProc != proc) break;
                    for (int i = 0; i < n; i++) {
                        int b = chunk[i] & 0xFF;
                        if (!inFrame) {
                            if (prev == 0xFF && b == 0xD8) {
                                inFrame = true;
                                frameBuf.reset();
                                frameBuf.write(0xFF);
                                frameBuf.write(0xD8);
                            }
                        } else {
                            frameBuf.write(b);
                            if (prev == 0xFF && b == 0xD9) {
                                inFrame = false;
                                if (target.size() >= 900) {
                                    // Bound memory on long recordings by keeping a rolling 30s preview window
                                    target.remove(0);
                                }
                                target.add(new VideoFrame((idx++) * 33L, frameBuf.toByteArray()));
                            }
                        }
                        prev = b;
                    }
                }
            } catch (Throwable ignored) {
            } finally {
                if (proc != null) proc.destroy();
            }
        }, "Aether-Studio-MP4-Preview");
        t.setDaemon(true);
        t.start();
    }

    private static List<VideoFrame> loadVideoFrames(File videoFile) {
        if (videoFile == null || !videoFile.isFile()) return Collections.emptyList();
        List<VideoFrame> out = new ArrayList<VideoFrame>();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(videoFile)))) {
            if (in.readInt() != 0x41455456) return out;
            in.readShort();
            while (true) {
                long timeMs;
                int len;
                try {
                    timeMs = in.readLong();
                    len = in.readInt();
                } catch (EOFException eof) {
                    break;
                }
                if (len <= 0 || len > 4 * 1024 * 1024) break;
                byte[] jpg = new byte[len];
                try {
                    in.readFully(jpg);
                } catch (EOFException eof) {
                    break;
                }
                out.add(new VideoFrame(timeMs, jpg));
            }
        } catch (IOException ignored) {
        }
        return out;
    }

    public synchronized boolean hasVideo() {
        return !videoFrames.isEmpty();
    }

    public synchronized int currentVideoFrameIndex() {
        if (videoFrames.isEmpty()) return -1;
        int lo = 0;
        int hi = videoFrames.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (videoFrames.get(mid).timeMs <= playheadMs) lo = mid;
            else hi = mid - 1;
        }
        return lo;
    }

    public synchronized VideoFrame videoFrame(int index) {
        if (index < 0 || index >= videoFrames.size()) return null;
        return videoFrames.get(index);
    }

    /** Non-blocking bounded LRU lookup; triggers async JPEG decode on cache miss. */
    public BufferedImage decodedPreviewImage(int index) {
        if (index < 0 || index >= videoFrames.size()) return null;
        BufferedImage cached = previewCache.getIfDecoded(index);
        if (cached != null) return cached;
        VideoFrame vf = videoFrames.get(index);
        if (vf != null) {
            previewCache.requestDecode(index, vf.jpegBytes);
            // Prefetch next 2 frames for smooth playback
            for (int lookahead = 1; lookahead <= 2; lookahead++) {
                if (index + lookahead < videoFrames.size()) {
                    VideoFrame next = videoFrames.get(index + lookahead);
                    if (next != null) previewCache.requestDecode(index + lookahead, next.jpegBytes);
                }
            }
        }
        return null;
    }

    private static Frame parseFrame(byte[] payload) {
        try (DataInputStream in = new DataInputStream(new java.io.ByteArrayInputStream(payload))) {
            long timeMs = in.readLong();
            double x = in.readDouble();
            double y = in.readDouble();
            double z = in.readDouble();
            float yaw = in.readFloat();
            float pitch = in.readFloat();
            long worldTime = in.readLong();
            int count = Math.max(0, Math.min(256, in.readUnsignedShort()));
            List<EntitySample> ents = new ArrayList<EntitySample>(count);
            for (int i = 0; i < count; i++) {
                ents.add(new EntitySample(in.readInt(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat()));
            }
            return new Frame(timeMs, x, y, z, yaw, pitch, worldTime, ents);
        } catch (IOException e) {
            return null;
        }
    }

    public synchronized void tick() {
        if (!playing || frames.isEmpty()) {
            lastTickMs = System.currentTimeMillis();
            return;
        }
        long now = System.currentTimeMillis();
        if (lastTickMs == 0L) lastTickMs = now;
        long dt = Math.max(0L, Math.min(100L, now - lastTickMs));
        lastTickMs = now;
        if (preview == null || preview.clips().isEmpty()) {
            playheadMs += Math.round(dt * speed);
        } else {
            double remaining = dt * speed;
            boolean found = false;
            for (dev.aether.fabric.studio.timeline.TimelineProject.Clip clip : preview.clips()) {
                if (playheadMs >= clip.outMs) continue;
                playheadMs = Math.max(playheadMs, clip.inMs);
                double window = (clip.outMs - playheadMs) / (double) clip.speed;
                if (remaining < window) {
                    playheadMs += Math.round(remaining * clip.speed);
                    found = true;
                    break;
                }
                remaining -= window;
                playheadMs = clip.outMs;
            }
            if (!found) { playing = false; playheadMs = durationMs(); }
        }
        long dur = durationMs();
        if (playheadMs >= dur) {
            playheadMs = dur;
            playing = false;
            audioPreview.stop();
        }
    }

    public synchronized Frame currentFrame() {
        if (frames.isEmpty()) return null;
        int lo = 0;
        int hi = frames.size() - 1;
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (frames.get(mid).timeMs <= playheadMs) lo = mid;
            else hi = mid - 1;
        }
        return frames.get(lo);
    }

    public synchronized CameraPathMath.Keyframe currentCamera() {
        if (!keyframes.isEmpty()) {
            return CameraPathMath.sample(keyframes, playheadMs, curve);
        }
        Frame f = currentFrame();
        if (f == null) return null;
        return new CameraPathMath.Keyframe(f.timeMs, f.x, f.y, f.z, f.yaw, f.pitch, 0.0F, 70.0F);
    }

    public synchronized void addKeyframeAtPlayhead() {
        Frame f = currentFrame();
        if (f == null) return;
        for (int i = 0; i < keyframes.size(); i++) {
            if (Math.abs(keyframes.get(i).timeMs - playheadMs) < 50L) {
                keyframes.remove(i);
                break;
            }
        }
        keyframes.add(new CameraPathMath.Keyframe(playheadMs, f.x, f.y, f.z, f.yaw, f.pitch, 0.0F, 70.0F));
        Collections.sort(keyframes, Comparator.comparingLong(k -> k.timeMs));
    }

    public synchronized void clearKeyframes() {
        keyframes.clear();
    }

    public synchronized int keyframeCount() { return keyframes.size(); }

    public synchronized List<CameraPathMath.Keyframe> keyframes() {
        return new ArrayList<CameraPathMath.Keyframe>(keyframes);
    }

    public synchronized void setPlaying(boolean play) {
        if (play && playheadMs >= durationMs()) playheadMs = 0L;
        this.playing = play;
        this.lastTickMs = System.currentTimeMillis();
        if (play) {
            audioPreview.start(playheadMs, speed);
        } else {
            audioPreview.stop();
        }
    }

    public synchronized boolean isPlaying() { return playing; }
    public synchronized float speed() { return speed; }
    public synchronized void cycleSpeed() {
        if (speed < 0.5F) speed = 0.5F;
        else if (speed < 1.0F) speed = 1.0F;
        else if (speed < 2.0F) speed = 2.0F;
        else if (speed < 4.0F) speed = 4.0F;
        else speed = 0.25F;
        if (playing) {
            audioPreview.start(playheadMs, speed);
        }
    }

    public synchronized CameraPathMath.Curve curve() { return curve; }
    public synchronized void cycleCurve() {
        CameraPathMath.Curve[] vals = CameraPathMath.Curve.values();
        curve = vals[(curve.ordinal() + 1) % vals.length];
    }

    public synchronized long playheadMs() { return playheadMs; }
    public synchronized void stepFrame(int direction) {
        setPlaying(false);
        int index=currentVideoFrameIndex();
        if(index<0) return;
        VideoFrame frame=videoFrame(Math.max(0,Math.min(videoFrames.size()-1,index+direction)));
        if(frame!=null) seekMs(frame.timeMs);
    }

    public synchronized void seekMs(long ms) {
        playheadMs = Math.max(0L, Math.min(durationMs(), ms));
        if (playing) {
            audioPreview.start(playheadMs, speed);
        }
    }

    public synchronized long durationMs() {
        return frames.isEmpty() ? 0L : Math.max(1L, frames.get(frames.size() - 1).timeMs);
    }

    public synchronized List<Frame> frames() { return frames; }
    public synchronized File loadedFile() { return loadedFile; }
    public synchronized String lastError() { return lastError; }
}
