package dev.aether.fabric.studio.encode;

import java.io.File;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Capability-probed video encoder registry (NVENC, AMF, QSV, VAAPI, libx264, libx265, PNG).
 * Runs a real 1-frame probe encode rather than trusting GPU names or FFmpeg listings.
 */
public final class EncoderRegistry {

    public enum Codec { H264, HEVC, AV1, LOSSLESS, PNG }

    public static final class EncoderInfo {
        public final String id;
        public final String label;
        public final Codec codec;
        public final boolean hardware;

        public EncoderInfo(String id, String label, Codec codec, boolean hardware) {
            this.id = id;
            this.label = label;
            this.codec = codec;
            this.hardware = hardware;
        }
    }

    private static volatile List<EncoderInfo> cached;

    private EncoderRegistry() {}

    public static synchronized List<EncoderInfo> probeAvailable(String ffmpegBin) {
        if (cached != null) return cached;
        List<EncoderInfo> found = new ArrayList<EncoderInfo>();
        if (ffmpegBin != null && !ffmpegBin.isEmpty()) {
            boolean isWin = System.getProperty("os.name", "").toLowerCase().contains("win");
            EncoderInfo[] candidates = isWin ? new EncoderInfo[] {
                new EncoderInfo("h264_nvenc", "NVIDIA NVENC H.264", Codec.H264, true),
                new EncoderInfo("hevc_nvenc", "NVIDIA NVENC HEVC", Codec.HEVC, true),
                new EncoderInfo("h264_amf", "AMD AMF H.264", Codec.H264, true),
                new EncoderInfo("h264_qsv", "Intel QSV H.264", Codec.H264, true),
                new EncoderInfo("libx264", "Software x264", Codec.H264, false),
                new EncoderInfo("libx265", "Software x265", Codec.HEVC, false)
            } : new EncoderInfo[] {
                new EncoderInfo("h264_nvenc", "NVIDIA NVENC H.264", Codec.H264, true),
                new EncoderInfo("h264_vaapi", "VAAPI H.264", Codec.H264, true),
                new EncoderInfo("h264_qsv", "Intel QSV H.264", Codec.H264, true),
                new EncoderInfo("libx264", "Software x264", Codec.H264, false),
                new EncoderInfo("libx265", "Software x265", Codec.HEVC, false)
            };
            for (EncoderInfo c : candidates) {
                if (testEncoder(ffmpegBin, c.id)) {
                    found.add(c);
                }
            }
        }
        found.add(new EncoderInfo("png_sequence", "PNG Image Sequence", Codec.PNG, false));
        cached = Collections.unmodifiableList(found);
        return cached;
    }

    public static EncoderInfo preferredH264(String ffmpegBin) {
        for (EncoderInfo info : probeAvailable(ffmpegBin)) {
            if (info.codec == Codec.H264) return info;
        }
        return new EncoderInfo("png_sequence", "PNG Image Sequence", Codec.PNG, false);
    }

    /** Executes an actual 64x64 1-frame test encode to verify driver/device support. */
    static boolean testEncoder(String ffmpegBin, String encoderId) {
        try {
            ProcessBuilder pb = new ProcessBuilder(
                ffmpegBin, "-v", "error",
                "-f", "lavfi", "-i", "color=c=black:s=64x64:d=0.04",
                "-frames:v", "1",
                "-c:v", encoderId,
                "-f", "null", "-"
            );
            pb.redirectErrorStream(true);
            Process p = pb.start();
            try (OutputStream ignored = p.getOutputStream()) {
                // close stdin immediately
            }
            byte[] drain = new byte[1024];
            while (p.getInputStream().read(drain) != -1) {
                // drain
            }
            return p.waitFor(3, TimeUnit.SECONDS) && p.exitValue() == 0;
        } catch (Throwable ignored) {
            return false;
        }
    }

    public static void invalidateCache() {
        cached = null;
    }

    public static boolean isValidOutputDir(File dir) {
        return dir != null && (dir.isDirectory() || dir.mkdirs());
    }
}
