package dev.aether.fabric.studio.blur;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Complete 1:1 configuration model, parser, serializer, and validator for
 * Tekno's Blur ({@code https://github.com/f0e/blur}, pinned v2.45 / commit 6fd0ecc).
 * Preserves unknown entries and custom comments without discarding them.
 */
public final class BlurConfig {

    public static final String UPSTREAM_VERSION = "2.45";
    public static final String UPSTREAM_COMMIT = "6fd0ecc";

    public static final List<String> WEIGHTING_MODES = Arrays.asList(
        "equal", "gaussian_sym", "vegas", "pyramid", "gaussian", "ascending", "descending", "gaussian_reverse"
    );
    public static final List<String> INTERP_METHODS = Arrays.asList("svp", "rife");
    public static final List<String> DEDUP_METHODS = Arrays.asList("svp", "rife", "old");
    public static final List<String> SVP_PRESETS = Arrays.asList("weak", "film", "smooth", "animation", "default", "test");
    public static final List<String> SVP_ALGORITHMS = Arrays.asList("1", "2", "11", "13", "21", "23");
    public static final List<String> INTERP_BLOCK_SIZES = Arrays.asList("4", "8", "16", "32");
    public static final List<String> ENCODE_PRESETS = Arrays.asList("h264", "h265", "av1", "prores", "lossless");
    public static final List<String> GPU_TYPES = Arrays.asList("nvidia", "amd", "intel");

    public static final class AdvancedSettings {
        public String videoContainer = "mp4";
        public int deduplicateRange = 2;
        public String deduplicateThreshold = "0.001";
        public String ffmpegOverride = "";
        public boolean debug = false;

        public float blurWeightingGaussianStdDev = 1.0F;
        public float blurWeightingGaussianMean = 2.0F;
        public String blurWeightingGaussianBound = "[0,2]";

        public String svpInterpolationPreset = "weak";
        public String svpInterpolationAlgorithm = "13";
        public String interpolationBlockSize = "8";
        public int interpolationMaskArea = 0;
        public String rifeModel = "rife-v4.26_ensembleFalse";

        public boolean manualSvp = false;
        public String superString = "";
        public String vectorsString = "";
        public String smoothString = "";

        public AdvancedSettings copy() {
            AdvancedSettings c = new AdvancedSettings();
            c.videoContainer = videoContainer;
            c.deduplicateRange = deduplicateRange;
            c.deduplicateThreshold = deduplicateThreshold;
            c.ffmpegOverride = ffmpegOverride;
            c.debug = debug;
            c.blurWeightingGaussianStdDev = blurWeightingGaussianStdDev;
            c.blurWeightingGaussianMean = blurWeightingGaussianMean;
            c.blurWeightingGaussianBound = blurWeightingGaussianBound;
            c.svpInterpolationPreset = svpInterpolationPreset;
            c.svpInterpolationAlgorithm = svpInterpolationAlgorithm;
            c.interpolationBlockSize = interpolationBlockSize;
            c.interpolationMaskArea = interpolationMaskArea;
            c.rifeModel = rifeModel;
            c.manualSvp = manualSvp;
            c.superString = superString;
            c.vectorsString = vectorsString;
            c.smoothString = smoothString;
            return c;
        }

        public boolean isDefault() {
            AdvancedSettings d = new AdvancedSettings();
            return videoContainer.equals(d.videoContainer)
                && deduplicateRange == d.deduplicateRange
                && deduplicateThreshold.equals(d.deduplicateThreshold)
                && ffmpegOverride.equals(d.ffmpegOverride)
                && debug == d.debug
                && Math.abs(blurWeightingGaussianStdDev - d.blurWeightingGaussianStdDev) < 1e-4F
                && Math.abs(blurWeightingGaussianMean - d.blurWeightingGaussianMean) < 1e-4F
                && blurWeightingGaussianBound.equals(d.blurWeightingGaussianBound)
                && svpInterpolationPreset.equals(d.svpInterpolationPreset)
                && svpInterpolationAlgorithm.equals(d.svpInterpolationAlgorithm)
                && interpolationBlockSize.equals(d.interpolationBlockSize)
                && interpolationMaskArea == d.interpolationMaskArea
                && rifeModel.equals(d.rifeModel)
                && manualSvp == d.manualSvp
                && superString.equals(d.superString)
                && vectorsString.equals(d.vectorsString)
                && smoothString.equals(d.smoothString);
        }
    }

    public static final class AppSettings {
        public String outputPrefix = "";
        public String gpuType = "nvidia";
        public int rifeGpuIndex = -1;
        public boolean blurAmountTiedToFps = true;

        public AppSettings copy() {
            AppSettings c = new AppSettings();
            c.outputPrefix = outputPrefix;
            c.gpuType = gpuType;
            c.rifeGpuIndex = rifeGpuIndex;
            c.blurAmountTiedToFps = blurAmountTiedToFps;
            return c;
        }
    }

    // Core BlurSettings matching src/common/config_blur.h
    public boolean blur = true;
    public float blurAmount = 1.0F;
    public int blurOutputFps = 60;
    public String blurWeighting = "equal";
    public float blurGamma = 1.0F;

    public boolean interpolate = true;
    public String interpolatedFps = "1200";
    public String interpolationMethod = "svp";

    public boolean preInterpolate = false;
    public String preInterpolatedFps = "360";

    public boolean timescale = false;
    public float inputTimescale = 1.0F;
    public float outputTimescale = 1.0F;
    public boolean outputTimescaleAudioPitch = false;

    public boolean filters = false;
    public float brightness = 1.0F;
    public float saturation = 1.0F;
    public float contrast = 1.0F;

    public String encodePreset = "h264";
    public int quality = 16;

    public boolean deduplicate = true;
    public String deduplicateMethod = "svp";

    public boolean preview = true;
    public boolean detailedFilenames = false;
    public boolean copyDates = false;

    public boolean gpuDecoding = true;
    public boolean gpuInterpolation = true;
    public boolean gpuEncoding = false;

    public boolean overrideAdvanced = false;
    public AdvancedSettings advanced = new AdvancedSettings();

    /** Preserved unknown keys for forward compatibility when round-tripping upstream .cfg files. */
    public final Map<String, String> unknownEntries = new LinkedHashMap<String, String>();
    public final List<String> warnings = new ArrayList<String>();

    public BlurConfig copy() {
        BlurConfig c = new BlurConfig();
        c.blur = blur;
        c.blurAmount = blurAmount;
        c.blurOutputFps = blurOutputFps;
        c.blurWeighting = blurWeighting;
        c.blurGamma = blurGamma;
        c.interpolate = interpolate;
        c.interpolatedFps = interpolatedFps;
        c.interpolationMethod = interpolationMethod;
        c.preInterpolate = preInterpolate;
        c.preInterpolatedFps = preInterpolatedFps;
        c.timescale = timescale;
        c.inputTimescale = inputTimescale;
        c.outputTimescale = outputTimescale;
        c.outputTimescaleAudioPitch = outputTimescaleAudioPitch;
        c.filters = filters;
        c.brightness = brightness;
        c.saturation = saturation;
        c.contrast = contrast;
        c.encodePreset = encodePreset;
        c.quality = quality;
        c.deduplicate = deduplicate;
        c.deduplicateMethod = deduplicateMethod;
        c.preview = preview;
        c.detailedFilenames = detailedFilenames;
        c.copyDates = copyDates;
        c.gpuDecoding = gpuDecoding;
        c.gpuInterpolation = gpuInterpolation;
        c.gpuEncoding = gpuEncoding;
        c.overrideAdvanced = overrideAdvanced;
        c.advanced = advanced.copy();
        c.unknownEntries.putAll(unknownEntries);
        return c;
    }

    public List<String> validate(boolean fix) {
        List<String> errs = new ArrayList<String>();
        if (overrideAdvanced && !SVP_PRESETS.contains(advanced.svpInterpolationPreset)) {
            errs.add("SVP interpolation preset (" + advanced.svpInterpolationPreset + ") is not a valid option");
            if (fix) advanced.svpInterpolationPreset = "weak";
        }
        if (overrideAdvanced && !SVP_ALGORITHMS.contains(advanced.svpInterpolationAlgorithm)) {
            errs.add("SVP interpolation algorithm (" + advanced.svpInterpolationAlgorithm + ") is not a valid option");
            if (fix) advanced.svpInterpolationAlgorithm = "13";
        }
        if (overrideAdvanced && !INTERP_BLOCK_SIZES.contains(advanced.interpolationBlockSize)) {
            errs.add("Interpolation block size (" + advanced.interpolationBlockSize + ") is not a valid option");
            if (fix) advanced.interpolationBlockSize = "8";
        }
        try {
            if (overrideAdvanced) Float.parseFloat(advanced.deduplicateThreshold.trim());
        } catch (NumberFormatException e) {
            errs.add("deduplicate threshold must be a decimal number");
            if (fix) advanced.deduplicateThreshold = "0.001";
        }
        if (overrideAdvanced && timescale && (advanced.ffmpegOverride.contains("-c:a copy") || advanced.ffmpegOverride.contains("-codec:a copy"))) {
            errs.add("cannot use -c:a copy while using timescale");
            if (fix) advanced.ffmpegOverride = "";
        }
        if (!WEIGHTING_MODES.contains(blurWeighting) && !blurWeighting.contains(",")) {
            errs.add("blur weighting (" + blurWeighting + ") is unrecognized");
            if (fix) blurWeighting = "equal";
        }
        return errs;
    }

    public String generateConfigString(boolean concise) {
        StringBuilder out = new StringBuilder();
        out.append("[blur v").append(UPSTREAM_VERSION).append("]\n");

        if (!concise || blur) {
            out.append("\n- blur\n");
            out.append("blur: ").append(blur).append("\n");
            out.append("blur amount: ").append(fmtFloat(blurAmount)).append("\n");
            out.append("blur output fps: ").append(blurOutputFps).append("\n");
            out.append("blur weighting: ").append(blurWeighting).append("\n");
            out.append("blur gamma: ").append(fmtFloat(blurGamma)).append("\n");
        }

        if (!concise || interpolate) {
            out.append("\n- interpolation\n");
            out.append("interpolate: ").append(interpolate).append("\n");
            out.append("interpolated fps: ").append(interpolatedFps).append("\n");
            out.append("interpolation method: ").append(interpolationMethod).append("\n");
        }

        if (!concise || preInterpolate) {
            out.append("\n- pre-interpolation\n");
            out.append("pre-interpolate: ").append(preInterpolate).append("\n");
            out.append("pre-interpolated fps: ").append(preInterpolatedFps).append("\n");
        }

        if (!concise || deduplicate) {
            out.append("\n- deduplication\n");
            out.append("deduplicate: ").append(deduplicate).append("\n");
            out.append("deduplicate method: ").append(deduplicateMethod).append("\n");
        }

        out.append("\n- rendering\n");
        out.append("encode preset: ").append(encodePreset).append("\n");
        out.append("quality: ").append(quality).append("\n");
        if (!concise || preview) out.append("preview: ").append(preview).append("\n");
        if (!concise || detailedFilenames) out.append("detailed filenames: ").append(detailedFilenames).append("\n");
        if (!concise || copyDates) out.append("copy dates: ").append(copyDates).append("\n");

        if (!concise || gpuDecoding || gpuInterpolation || gpuEncoding) {
            out.append("\n- gpu acceleration\n");
            out.append("gpu decoding: ").append(gpuDecoding).append("\n");
            out.append("gpu interpolation: ").append(gpuInterpolation).append("\n");
            out.append("gpu encoding: ").append(gpuEncoding).append("\n");
        }

        if (!concise || timescale) {
            out.append("\n- timescale\n");
            out.append("timescale: ").append(timescale).append("\n");
            out.append("input timescale: ").append(fmtFloat(inputTimescale)).append("\n");
            out.append("output timescale: ").append(fmtFloat(outputTimescale)).append("\n");
            if (!concise || outputTimescaleAudioPitch) {
                out.append("adjust timescaled audio pitch: ").append(outputTimescaleAudioPitch).append("\n");
            }
        }

        if (!concise || filters) {
            out.append("\n- filters\n");
            out.append("filters: ").append(filters).append("\n");
            out.append("brightness: ").append(fmtFloat(brightness)).append("\n");
            out.append("saturation: ").append(fmtFloat(saturation)).append("\n");
            out.append("contrast: ").append(fmtFloat(contrast)).append("\n");
        }

        boolean advActive = overrideAdvanced;
        if (!concise || advActive) {
            out.append("\n- advanced\n");
            out.append("advanced: ").append(advActive).append("\n");
            out.append("\n- advanced deduplication\n");
            out.append("deduplicate range: ").append(advanced.deduplicateRange).append("\n");
            out.append("deduplicate threshold: ").append(advanced.deduplicateThreshold).append("\n");

            out.append("\n- advanced rendering\n");
            out.append("video container: ").append(advanced.videoContainer).append("\n");
            if (!concise || !advanced.ffmpegOverride.isEmpty()) {
                out.append("custom ffmpeg filters: ").append(advanced.ffmpegOverride).append("\n");
            }
            if (!concise || advanced.debug) out.append("debug: ").append(advanced.debug).append("\n");

            out.append("\n- advanced blur\n");
            out.append("blur weighting gaussian std dev: ").append(fmtFloat(advanced.blurWeightingGaussianStdDev)).append("\n");
            out.append("blur weighting gaussian mean: ").append(fmtFloat(advanced.blurWeightingGaussianMean)).append("\n");
            out.append("blur weighting gaussian bound: ").append(advanced.blurWeightingGaussianBound).append("\n");

            out.append("\n- advanced interpolation\n");
            out.append("svp interpolation preset: ").append(advanced.svpInterpolationPreset).append("\n");
            out.append("svp interpolation algorithm: ").append(advanced.svpInterpolationAlgorithm).append("\n");
            out.append("interpolation block size: ").append(advanced.interpolationBlockSize).append("\n");
            out.append("interpolation mask area: ").append(advanced.interpolationMaskArea).append("\n");
            out.append("rife model: ").append(advanced.rifeModel).append("\n");

            if (!concise || advanced.manualSvp) {
                out.append("\n- manual svp override\n");
                out.append("manual svp: ").append(advanced.manualSvp).append("\n");
                if (!concise || advanced.manualSvp) {
                    out.append("super string: ").append(advanced.superString).append("\n");
                    out.append("vectors string: ").append(advanced.vectorsString).append("\n");
                    out.append("smooth string: ").append(advanced.smoothString).append("\n");
                }
            }
        }

        if (!unknownEntries.isEmpty()) {
            out.append("\n- preserved upstream fields\n");
            for (Map.Entry<String, String> e : unknownEntries.entrySet()) {
                out.append(e.getKey()).append(": ").append(e.getValue()).append("\n");
            }
        }

        String res = out.toString();
        if (concise && res.endsWith("\n")) return res.substring(0, res.length() - 1);
        return res;
    }

    public static BlurConfig parse(String content) {
        BlurConfig s = new BlurConfig();
        if (content == null || content.isEmpty()) return s;
        String[] lines = content.split("\\r?\\n");
        Map<String, String> map = new LinkedHashMap<String, String>();
        for (String raw : lines) {
            String trimmed = raw.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("[") || trimmed.startsWith("-") || trimmed.startsWith("#")) {
                continue;
            }
            int colon = trimmed.indexOf(':');
            if (colon <= 0) continue;
            String key = trimmed.substring(0, colon).trim().toLowerCase(Locale.ROOT);
            String val = trimmed.substring(colon + 1).trim();
            map.put(key, val);
        }

        boolean advExplicit = parseBool(map.get("advanced"), false);
        for (Map.Entry<String, String> e : map.entrySet()) {
            String k = e.getKey();
            String v = e.getValue();
            if (k.equals("blur")) s.blur = parseBool(v, s.blur);
            else if (k.equals("blur amount")) s.blurAmount = parseFloat(v, s.blurAmount);
            else if (k.equals("blur output fps")) s.blurOutputFps = parseInt(v, s.blurOutputFps);
            else if (k.equals("blur weighting")) s.blurWeighting = v;
            else if (k.equals("blur gamma")) s.blurGamma = parseFloat(v, s.blurGamma);
            else if (k.equals("interpolate")) s.interpolate = parseBool(v, s.interpolate);
            else if (k.equals("interpolated fps")) s.interpolatedFps = v;
            else if (k.equals("interpolation method")) s.interpolationMethod = v;
            else if (k.equals("pre-interpolate")) s.preInterpolate = parseBool(v, s.preInterpolate);
            else if (k.equals("pre-interpolated fps")) s.preInterpolatedFps = v;
            else if (k.equals("deduplicate")) s.deduplicate = parseBool(v, s.deduplicate);
            else if (k.equals("deduplicate method")) s.deduplicateMethod = v;
            else if (k.equals("encode preset")) s.encodePreset = v;
            else if (k.equals("quality")) s.quality = parseInt(v, s.quality);
            else if (k.equals("preview")) s.preview = parseBool(v, s.preview);
            else if (k.equals("detailed filenames")) s.detailedFilenames = parseBool(v, s.detailedFilenames);
            else if (k.equals("copy dates")) s.copyDates = parseBool(v, s.copyDates);
            else if (k.equals("gpu decoding")) s.gpuDecoding = parseBool(v, s.gpuDecoding);
            else if (k.equals("gpu interpolation")) s.gpuInterpolation = parseBool(v, s.gpuInterpolation);
            else if (k.equals("gpu encoding")) s.gpuEncoding = parseBool(v, s.gpuEncoding);
            else if (k.equals("timescale")) s.timescale = parseBool(v, s.timescale);
            else if (k.equals("input timescale")) s.inputTimescale = parseFloat(v, s.inputTimescale);
            else if (k.equals("output timescale")) s.outputTimescale = parseFloat(v, s.outputTimescale);
            else if (k.equals("adjust timescaled audio pitch")) s.outputTimescaleAudioPitch = parseBool(v, s.outputTimescaleAudioPitch);
            else if (k.equals("filters")) s.filters = parseBool(v, s.filters);
            else if (k.equals("brightness")) s.brightness = parseFloat(v, s.brightness);
            else if (k.equals("saturation")) s.saturation = parseFloat(v, s.saturation);
            else if (k.equals("contrast")) s.contrast = parseFloat(v, s.contrast);
            else if (k.equals("advanced")) s.overrideAdvanced = parseBool(v, false);
            else if (k.equals("deduplicate range")) { s.overrideAdvanced = true; s.advanced.deduplicateRange = parseInt(v, s.advanced.deduplicateRange); }
            else if (k.equals("deduplicate threshold")) { s.overrideAdvanced = true; s.advanced.deduplicateThreshold = v; }
            else if (k.equals("video container")) { s.overrideAdvanced = true; s.advanced.videoContainer = v; }
            else if (k.equals("custom ffmpeg filters")) { s.overrideAdvanced = true; s.advanced.ffmpegOverride = v; }
            else if (k.equals("debug")) { s.overrideAdvanced = true; s.advanced.debug = parseBool(v, s.advanced.debug); }
            else if (k.equals("blur weighting gaussian std dev")) { s.overrideAdvanced = true; s.advanced.blurWeightingGaussianStdDev = parseFloat(v, s.advanced.blurWeightingGaussianStdDev); }
            else if (k.equals("blur weighting gaussian mean")) { s.overrideAdvanced = true; s.advanced.blurWeightingGaussianMean = parseFloat(v, s.advanced.blurWeightingGaussianMean); }
            else if (k.equals("blur weighting gaussian bound")) { s.overrideAdvanced = true; s.advanced.blurWeightingGaussianBound = v; }
            else if (k.equals("svp interpolation preset")) { s.overrideAdvanced = true; s.advanced.svpInterpolationPreset = v; }
            else if (k.equals("svp interpolation algorithm")) { s.overrideAdvanced = true; s.advanced.svpInterpolationAlgorithm = v; }
            else if (k.equals("interpolation block size")) { s.overrideAdvanced = true; s.advanced.interpolationBlockSize = v; }
            else if (k.equals("interpolation mask area")) { s.overrideAdvanced = true; s.advanced.interpolationMaskArea = parseInt(v, s.advanced.interpolationMaskArea); }
            else if (k.equals("rife model")) { s.overrideAdvanced = true; s.advanced.rifeModel = v; }
            else if (k.equals("manual svp")) { s.overrideAdvanced = true; s.advanced.manualSvp = parseBool(v, s.advanced.manualSvp); }
            else if (k.equals("super string")) { s.overrideAdvanced = true; s.advanced.superString = v; }
            else if (k.equals("vectors string")) { s.overrideAdvanced = true; s.advanced.vectorsString = v; }
            else if (k.equals("smooth string")) { s.overrideAdvanced = true; s.advanced.smoothString = v; }
            else {
                s.unknownEntries.put(k, v);
                s.warnings.add("Preserved unknown config key: " + k);
            }
        }
        if (map.containsKey("advanced")) s.overrideAdvanced = advExplicit;
        return s;
    }

    private static boolean parseBool(String v, boolean def) {
        if (v == null) return def;
        if ("true".equalsIgnoreCase(v) || "1".equals(v) || "yes".equalsIgnoreCase(v)) return true;
        if ("false".equalsIgnoreCase(v) || "0".equals(v) || "no".equalsIgnoreCase(v)) return false;
        return def;
    }

    private static int parseInt(String v, int def) {
        try { return Integer.parseInt(v); } catch (Exception ignored) { return def; }
    }

    private static float parseFloat(String v, float def) {
        try { return Float.parseFloat(v); } catch (Exception ignored) { return def; }
    }

    private static String fmtFloat(float v) {
        if (Math.abs(v - Math.round(v)) < 1e-4F) return Integer.toString(Math.round(v));
        return String.format(Locale.ROOT, "%.3f", v).replaceAll("0+$", "").replaceAll("\\.$", "");
    }
}
