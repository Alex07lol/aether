package dev.aether.fabric.studio.audio;

import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.TargetDataLine;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Independent audio track & device manager for Game, Desktop, and Microphone tracks.
 * Desktop and Microphone capture are disabled by default and require explicit user opt-in.
 */
public final class AudioTrackManager {

    public enum SourceType { GAME_AUDIO, DESKTOP_AUDIO, MICROPHONE }

    public static final class TrackState {
        public final SourceType type;
        public boolean enabled;
        public boolean muted;
        public float volume = 1.0F;
        public int fadeInMs;
        public int fadeOutMs;
        public String deviceName = "Default";

        public TrackState(SourceType type, boolean defaultEnabled) {
            this.type = type;
            this.enabled = defaultEnabled;
        }
    }

    private final TrackState gameTrack = new TrackState(SourceType.GAME_AUDIO, true);
    private final TrackState desktopTrack = new TrackState(SourceType.DESKTOP_AUDIO, false);
    private final TrackState micTrack = new TrackState(SourceType.MICROPHONE, false);

    public TrackState track(SourceType type) {
        if (type == SourceType.DESKTOP_AUDIO) return desktopTrack;
        if (type == SourceType.MICROPHONE) return micTrack;
        return gameTrack;
    }

    /** Enumerate real capture mixers on a worker thread, plus Windows WASAPI loopback. */
    public static List<String> listCaptureDevices() {
        List<String> names = new ArrayList<String>();
        if (GameStream.isWindows()) {
            names.add(RecordingAudio.DESKTOP_WIN);
        }

        try {
            for (Mixer.Info info : AudioSystem.getMixerInfo()) {
                Mixer m = AudioSystem.getMixer(info);
                if (m.getTargetLineInfo(new javax.sound.sampled.Line.Info(TargetDataLine.class)).length > 0 && !names.contains(info.getName())) {
                    names.add(info.getName());
                }
            }
        } catch (RuntimeException | LinkageError ignored) {
        }
        return Collections.unmodifiableList(names);
    }

    public static float[] computeWaveformPeaks(byte[] pcm16Le, int bucketCount) {
        int buckets = Math.max(1, bucketCount);
        float[] peaks = new float[buckets];
        if (pcm16Le == null || pcm16Le.length < 2) return peaks;
        int samples = pcm16Le.length / 2;
        int perBucket = Math.max(1, samples / buckets);
        for (int b = 0; b < buckets; b++) {
            int start = b * perBucket;
            int end = Math.min(samples, start + perBucket);
            int maxAbs = 0;
            for (int s = start; s < end; s++) {
                int lo = pcm16Le[s * 2] & 0xFF;
                int hi = pcm16Le[s * 2 + 1];
                int sample = (hi << 8) | lo;
                int abs = Math.abs(sample);
                if (abs > maxAbs) maxAbs = abs;
            }
            peaks[b] = Math.min(1.0F, maxAbs / 32768.0F);
        }
        return peaks;
    }
}
