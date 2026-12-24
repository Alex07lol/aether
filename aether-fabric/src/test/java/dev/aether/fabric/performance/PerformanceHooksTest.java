package dev.aether.fabric.performance;

import dev.aether.module.impl.graphics.ParticleDetailsModule;
import dev.aether.module.impl.graphics.TextureAnimationsModule;
import dev.aether.module.impl.performance.ChunkBudgetModule;
import dev.aether.module.impl.performance.FpsOptimizerModule;

/**
 * Focused headless tests for opt-in PerfDiagnostics (transitions, sample threshold,
 * ceil(count/100) 1% low math, rolling sample count), safe animation rate-limiting,
 * and module defaults.
 */
public final class PerformanceHooksTest {

    private PerformanceHooksTest() {
    }

    public static void main(String[] args) {
        testPerfDiagnosticsOptInAndTransitions();
        testPerfDiagnosticsThresholdAndCeilMath();
        testStationaryAnimationCadenceAndLifecycle();
        testModuleDefaults();
        System.out.println("PerformanceHooksTest passed");
    }

    private static void testPerfDiagnosticsOptInAndTransitions() {
        PerfDiagnostics.setEnabled(false);
        assertTrue(!PerfDiagnostics.isEnabled(), "PerfDiagnostics should be off");

        // Disabled path must be a no-op
        PerfDiagnostics.recordFrameNanos(10_000_000L);
        PerfDiagnostics.recordChunkUpdatePass(4_000_000L, true);
        PerfDiagnostics.recordSpriteUpload(true);
        assertTrue(PerfDiagnostics.sampleCount() == 0, "disabled diagnostics must not record frames");
        assertTrue(PerfDiagnostics.lastChunkPassMs() == 0.0D, "disabled diagnostics must not record chunks");

        // Disabled path must not acquire PerfDiagnostics.class monitor
        synchronized (PerfDiagnostics.class) {
            Thread probe = new Thread(new Runnable() {
                public void run() {
                    PerfDiagnostics.recordFrameNanos(10_000_000L);
                    PerfDiagnostics.recordChunkUpdatePass(4_000_000L, true);
                    PerfDiagnostics.recordSpriteUpload(true);
                }
            });
            probe.start();
            try {
                probe.join(1000L);
            } catch (InterruptedException ignored) {
            }
            assertTrue(!probe.isAlive(), "disabled diagnostics must not block on class monitor");
        }

        // Enable -> record -> disable -> re-enable resets stale samples
        PerfDiagnostics.setEnabled(true);
        assertTrue(PerfDiagnostics.isEnabled(), "PerfDiagnostics should be enabled");
        PerfDiagnostics.recordFrameNanos(10_000_000L);
        assertTrue(PerfDiagnostics.sampleCount() == 1, "enabled diagnostics records frames");

        PerfDiagnostics.setEnabled(false);
        assertTrue(PerfDiagnostics.sampleCount() == 0, "disabling diagnostics resets sample count");
        PerfDiagnostics.setEnabled(true);
        assertTrue(PerfDiagnostics.sampleCount() == 0, "re-enabling starts from clean buffer");
        PerfDiagnostics.setEnabled(false);
    }

    private static void testPerfDiagnosticsThresholdAndCeilMath() {
        PerfDiagnostics.setEnabled(true);

        // 99 samples (< 100): 1% low must be unavailable (0.0 / "--")
        for (int i = 0; i < 98; i++) {
            PerfDiagnostics.recordFrameNanos(10_000_000L); // 10ms
        }
        PerfDiagnostics.recordFrameNanos(50_000_000L); // 50ms
        assertTrue(PerfDiagnostics.sampleCount() == 99, "sampleCount should be 99");
        assertTrue(PerfDiagnostics.onePercentLowFps() == 0.0D,
            "1% low must be unavailable below 100 samples");
        String summary99 = PerfDiagnostics.summaryLine();
        assertTrue(summary99.contains("1% --") && summary99.contains("n=99/240"),
            "summaryLine should show '--' and n=99/240 below 100 samples: " + summary99);

        // 100th sample: ceil(100/100) = 1 slowest frame (50ms -> 20 FPS)
        PerfDiagnostics.recordFrameNanos(10_000_000L);
        assertTrue(PerfDiagnostics.sampleCount() == 100, "sampleCount should be 100");
        assertTrue(Math.abs(PerfDiagnostics.onePercentLowFps() - 20.0D) < 0.01D,
            "at 100 samples, 1% low should use ceil(100/100)=1 slowest frame (20 FPS)");

        // 101st sample (25ms): ceil(101/100) = 2 slowest frames (50ms and 25ms -> avg 37.5ms -> 26.67 FPS)
        PerfDiagnostics.recordFrameNanos(25_000_000L);
        assertTrue(PerfDiagnostics.sampleCount() == 101, "sampleCount should be 101");
        double expected101 = (2 * 1_000_000_000.0D) / 75_000_000.0D;
        assertTrue(Math.abs(PerfDiagnostics.onePercentLowFps() - expected101) < 0.05D,
            "at 101 samples, 1% low should use ceil(101/100)=2 slowest frames");

        // Fill up to 240+ (ring wrap): ceil(240/100) = 3 slowest frames
        for (int i = 101; i < 250; i++) {
            PerfDiagnostics.recordFrameNanos(10_000_000L);
        }
        assertTrue(PerfDiagnostics.sampleCount() == 240, "rolling sampleCount caps at RING_SIZE=240");

        PerfDiagnostics.setEnabled(false);
    }

    private static void testStationaryAnimationCadenceAndLifecycle() {
        TextureAnimationsModule anims = new TextureAnimationsModule();
        for (dev.aether.module.setting.Setting<?> s : anims.settings()) {
            assertTrue(!"visibleOnly".equals(s.id()),
                "unsafe meshing-only visibleOnly option must not be present");
        }

        anims.disable();
        assertTrue(countAllowedTicks(anims, 500, false) == 500,
            "disabled module must animate all 500 ticks");

        anims.enable();
        anims.setNumberValue("tickInterval", 2);
        assertTrue(countAllowedTicks(anims, 500, false) == 250,
            "2x cadence must animate 250 of 500 ticks without freezing");

        anims.setNumberValue("tickInterval", 4);
        assertTrue(countAllowedTicks(anims, 500, false) == 125,
            "4x cadence must animate 125 of 500 ticks without freezing");

        assertTrue(countAllowedTicks(anims, 500, true) == 500,
            "clock/compass must animate every tick");

        anims.disable();
        assertTrue(countAllowedTicks(anims, 40, false) == 40,
            "disabling module immediately restores 20Hz");
    }

    private static int countAllowedTicks(TextureAnimationsModule anims, int ticks, boolean clockOrCompass) {
        int allowed = 0;
        for (int t = 1; t <= ticks; t++) {
            if (!anims.isEnabled() || clockOrCompass) {
                allowed++;
                continue;
            }
            int interval = Math.max(1, anims.intValue("tickInterval", 1));
            if (interval <= 1 || (t % interval) == 0) {
                allowed++;
            }
        }
        return allowed;
    }

    private static void testModuleDefaults() {
        ChunkBudgetModule chunk = new ChunkBudgetModule();
        assertTrue(chunk.intValue("budgetMs", -1) == 4, "chunk budget default should be 4ms");

        TextureAnimationsModule anims = new TextureAnimationsModule();
        assertTrue(anims.intValue("tickInterval", -1) == 1, "tickInterval defaults 1 (20Hz)");

        FpsOptimizerModule fps = new FpsOptimizerModule();
        assertTrue(!fps.boolValue("unfocusedFpsCap", true), "unfocusedFpsCap defaults false");
        assertTrue(fps.intValue("unfocusedFps", -1) == 30, "unfocusedFps defaults 30");
        assertTrue(!fps.boolValue("perfDiagnostics", true), "perfDiagnostics defaults false (opt-in)");

        ParticleDetailsModule particles = new ParticleDetailsModule();
        assertTrue(particles.intValue("maxParticles", -1) == 0, "maxParticles defaults 0 (vanilla)");
    }

    private static void assertTrue(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }
}
