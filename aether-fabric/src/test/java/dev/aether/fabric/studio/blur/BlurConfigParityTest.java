package dev.aether.fabric.studio.blur;

import dev.aether.fabric.studio.blur.BlurRuntimeManager.BlurJob;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

/** Tests 1:1 upstream Tekno's Blur v2.45 config round-trip, validation, weighting math, store CRUD, and progress parsing. */
public final class BlurConfigParityTest {

    public static void main(String[] args) throws Exception {
        testConfigRoundTripAndUnknownPreservation();
        testValidationFixesInvalidValues();
        testWeightingCurvesAndCustomWeights();
        testUserConfigStoreHasZeroPresetsAndSupportsCrud();
        testProgressParsingAndRuntimeProbe();
        System.out.println("BlurConfigParityTest passed");
    }

    private static void testConfigRoundTripAndUnknownPreservation() {
        BlurConfig defaults = new BlurConfig();
        assertTrue(!BlurConfig.parse(defaults.generateConfigString(false)).overrideAdvanced, "default advanced remains off");
        defaults.advanced.videoContainer = "mkv";
        BlurConfig disabled = BlurConfig.parse(defaults.generateConfigString(false));
        assertTrue(!disabled.overrideAdvanced && "mkv".equals(disabled.advanced.videoContainer),
            "explicit opt-out preserves hidden settings");
        assertTrue(BlurConfig.parse("video container: mkv").overrideAdvanced, "legacy config without toggle");

        BlurConfig orig = new BlurConfig();
        orig.blurAmount = 1.35F;
        orig.blurOutputFps = 120;
        orig.blurWeighting = "gaussian_sym";
        orig.blurGamma = 1.4F;
        orig.interpolatedFps = "5x";
        orig.interpolationMethod = "rife";
        orig.preInterpolate = true;
        orig.preInterpolatedFps = "240";
        orig.timescale = true;
        orig.inputTimescale = 0.5F;
        orig.outputTimescale = 1.25F;
        orig.outputTimescaleAudioPitch = true;
        orig.filters = true;
        orig.brightness = 1.1F;
        orig.saturation = 1.2F;
        orig.contrast = 1.05F;
        orig.encodePreset = "h265";
        orig.quality = 14;
        orig.overrideAdvanced = true;
        orig.advanced.videoContainer = "mkv";
        orig.advanced.deduplicateThreshold = "0.002";
        orig.advanced.svpInterpolationPreset = "film";
        orig.advanced.rifeModel = "rife-v4.26_ensembleTrue";
        orig.unknownEntries.put("future_upstream_key", "custom_value");

        String serialized = orig.generateConfigString(false);
        assertTrue(serialized.startsWith("[blur v" + BlurConfig.UPSTREAM_VERSION + "]"), "upstream header exact");
        BlurConfig parsed = BlurConfig.parse(serialized);
        assertTrue(Math.abs(parsed.blurAmount - 1.35F) < 1e-3F, "blurAmount preserved");
        assertTrue(parsed.blurOutputFps == 120, "blurOutputFps preserved");
        assertTrue("5x".equals(parsed.interpolatedFps), "multiplier interpolatedFps preserved");
        assertTrue("rife".equals(parsed.interpolationMethod), "interpolationMethod preserved");
        assertTrue(parsed.preInterpolate && "240".equals(parsed.preInterpolatedFps), "pre-interp preserved");
        assertTrue(parsed.timescale && parsed.outputTimescaleAudioPitch, "timescale preserved");
        assertTrue(parsed.filters && Math.abs(parsed.saturation - 1.2F) < 1e-3F, "filters preserved");
        assertTrue("mkv".equals(parsed.advanced.videoContainer), "advanced videoContainer preserved");
        assertTrue("custom_value".equals(parsed.unknownEntries.get("future_upstream_key")), "unknown key preserved");
    }

    private static void testValidationFixesInvalidValues() {
        BlurConfig bad = new BlurConfig();
        bad.overrideAdvanced = true;
        bad.advanced.svpInterpolationPreset = "invalid_preset";
        bad.advanced.svpInterpolationAlgorithm = "999";
        bad.advanced.deduplicateThreshold = "not_a_number";
        bad.timescale = true;
        bad.advanced.ffmpegOverride = "-c:a copy";

        List<String> errs = bad.validate(false);
        assertTrue(errs.size() == 4, "expected 4 validation errors, got " + errs.size());

        bad.validate(true);
        assertTrue(bad.validate(false).isEmpty(), "validate(true) repaired all invalid options");
    }

    private static void testWeightingCurvesAndCustomWeights() {
        BlurConfig c = new BlurConfig();
        for (String mode : BlurConfig.WEIGHTING_MODES) {
            c.blurWeighting = mode;
            double[] w = BlurWeightingMath.computeWeights(c, 16);
            assertTrue(w.length == 16, "curve sample length ok for " + mode);
            double max = 0.0D;
            for (double v : w) {
                assertTrue(v >= 0.0D && v <= 1.0001D, "weight normalized in [0,1]");
                if (v > max) max = v;
            }
            assertTrue(max > 0.99D, "curve normalized to peak 1.0 for " + mode);
        }
        c.blurWeighting = "1, 2, 4, 2, 1";
        double[] custom = BlurWeightingMath.computeWeights(c, 5);
        assertTrue(Math.abs(custom[2] - 1.0D) < 1e-4D && Math.abs(custom[0] - 0.25D) < 1e-4D,
            "comma-separated custom weights normalized accurately");
    }

    private static void testUserConfigStoreHasZeroPresetsAndSupportsCrud() throws Exception {
        File gameDir = Files.createTempDirectory("aether-blur-cfg").toFile();
        // Zero Aether-created presets!
        assertTrue(BlurConfigStore.listNames(gameDir).isEmpty(), "must ship zero predefined presets");

        String n1 = BlurConfigStore.createBlank(gameDir, "my-config");
        assertTrue("my-config".equals(n1), "user config created");
        String dup = BlurConfigStore.duplicate(gameDir, n1);
        assertTrue(BlurConfigStore.rename(gameDir, dup, "renamed-cfg"), "rename works");
        assertTrue(BlurConfigStore.listNames(gameDir).size() == 2, "2 user configs exist");

        File ext = new File(gameDir, "upstream-import.cfg");
        Files.write(ext.toPath(), ("[blur v2.45]\nblur amount: 0.9\ninterpolated fps: 960\n").getBytes(StandardCharsets.UTF_8));
        String imported = BlurConfigStore.importFile(gameDir, ext);
        BlurConfig loaded = BlurConfigStore.load(gameDir, imported);
        assertTrue(Math.abs(loaded.blurAmount - 0.9F) < 1e-3F && "960".equals(loaded.interpolatedFps), "import parsed cleanly");

        assertTrue(BlurConfigStore.delete(gameDir, n1), "delete works");
        deleteTree(gameDir);
    }

    private static void testProgressParsingAndRuntimeProbe() {
        BlurJob job = new BlurJob("blur-1", new File("clip.mp4"), "test", new BlurConfig());
        BlurRuntimeManager.parseProgressLine(job, "Rendering: frame 120/240 (50.0%) 48.5 fps");
        assertTrue(job.currentFrame == 120 && job.totalFrames == 240, "parsed frames 120/240");
        assertTrue(Math.abs(job.progress - 0.5F) < 0.01F, "parsed 50% progress");
        assertTrue(Math.abs(job.renderFps - 48.5F) < 0.1F, "parsed render fps");
        BlurRuntimeManager.parseProgressLine(job, "75.0% complete (180/240, 49.12 fps)");
        assertTrue(job.currentFrame == 180 && job.totalFrames == 240 && job.progress == 0.75F
            && Math.abs(job.renderFps - 49.12F) < 0.01F, "upstream CLI progress");
        BlurRuntimeManager.parseProgressLine(job, "80.0% complete (192/240)");
        assertTrue(job.currentFrame == 192, "upstream CLI without fps");
        // Verify discovery method executes cleanly without throwing
        BlurRuntimeManager.instance().findBlurCli(null);
    }

    private static void deleteTree(File f) {
        File[] kids = f.listFiles();
        if (kids != null) for (File k : kids) deleteTree(k);
        f.delete();
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) throw new AssertionError(msg);
    }
}
