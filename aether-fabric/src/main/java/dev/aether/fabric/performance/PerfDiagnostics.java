package dev.aether.fabric.performance;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Opt-in, default-off performance diagnostics:
 * <ul>
 *   <li>240-frame ring buffer for average FPS, 1% low FPS (requires &ge;100 samples,
 *       using {@code ceil(count / 100.0)}), and max frame spike (ms).</li>
 *   <li>Chunk update pass timing &amp; budget-cap counter.</li>
 *   <li>Animated sprite upload &amp; skip counter.</li>
 *   <li>1 Hz JVM heap and GC pause delta sampling.</li>
 * </ul>
 * When disabled, every {@code record*} method returns immediately on a single volatile read.
 */
public final class PerfDiagnostics {

    public static final int RING_SIZE = 240;
    public static final int MIN_ONE_PERCENT_SAMPLES = 100;

    private static volatile boolean enabled;

    private static final long[] frameNanos = new long[RING_SIZE];
    private static final long[] scratch = new long[RING_SIZE];
    private static int cursor;
    private static int count;
    private static long lastFrameStamp;

    private static int chunkPasses;
    private static int chunkBudgetCaps;
    private static long lastChunkPassNs;
    private static int spriteTotal;
    private static int spriteSkipped;

    private static int chunkPassesPerSec;
    private static int chunkCapsPerSec;
    private static int spriteTotalPerSec;
    private static int spriteSkippedPerSec;

    private static long lastSecondMs;
    private static long prevGcCount;
    private static long prevGcTimeMs;
    private static long gcCountDelta;
    private static long gcPauseMsDelta;
    private static long usedHeapMb;
    private static long maxHeapMb;

    private PerfDiagnostics() {
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static void setEnabled(boolean value) {
        if (enabled != value) {
            enabled = value;
            reset();
        }
    }

    /** Called once per rendered frame from the client render loop. */
    public static void recordFrame() {
        if (!enabled) {
            return;
        }
        long now = System.nanoTime();
        if (lastFrameStamp != 0L) {
            recordFrameNanos(now - lastFrameStamp);
        }
        lastFrameStamp = now;
        pollSecondIfDue(System.currentTimeMillis());
    }

    /** Visible for deterministic unit tests. */
    public static void recordFrameNanos(long nanos) {
        if (!enabled || nanos <= 0L) {
            return;
        }
        synchronized (PerfDiagnostics.class) {
            if (!enabled) {
                return;
            }
            frameNanos[cursor] = nanos;
            cursor = (cursor + 1) % RING_SIZE;
            if (count < RING_SIZE) {
                count++;
            }
        }
    }

    public static void recordChunkUpdatePass(long elapsedNs, boolean capped) {
        if (!enabled) {
            return;
        }
        synchronized (PerfDiagnostics.class) {
            if (!enabled) {
                return;
            }
            chunkPasses++;
            lastChunkPassNs = elapsedNs;
            if (capped) {
                chunkBudgetCaps++;
            }
        }
    }

    public static void recordSpriteUpload(boolean skipped) {
        if (!enabled) {
            return;
        }
        synchronized (PerfDiagnostics.class) {
            if (!enabled) {
                return;
            }
            spriteTotal++;
            if (skipped) {
                spriteSkipped++;
            }
        }
    }

    private static void pollSecondIfDue(long nowMs) {
        if (lastSecondMs == 0L) {
            lastSecondMs = nowMs;
            sampleGc();
            return;
        }
        if (nowMs - lastSecondMs < 1000L) {
            return;
        }
        lastSecondMs = nowMs;
        synchronized (PerfDiagnostics.class) {
            chunkPassesPerSec = chunkPasses;
            chunkCapsPerSec = chunkBudgetCaps;
            spriteTotalPerSec = spriteTotal;
            spriteSkippedPerSec = spriteSkipped;
            chunkPasses = 0;
            chunkBudgetCaps = 0;
            spriteTotal = 0;
            spriteSkipped = 0;
        }
        sampleGc();
    }

    private static void sampleGc() {
        Runtime rt = Runtime.getRuntime();
        usedHeapMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
        maxHeapMb = rt.maxMemory() / (1024L * 1024L);

        long totalCount = 0L;
        long totalTime = 0L;
        List<GarbageCollectorMXBean> beans = ManagementFactory.getGarbageCollectorMXBeans();
        for (int i = 0; i < beans.size(); i++) {
            GarbageCollectorMXBean bean = beans.get(i);
            long c = bean.getCollectionCount();
            long t = bean.getCollectionTime();
            if (c > 0L) totalCount += c;
            if (t > 0L) totalTime += t;
        }
        gcCountDelta = Math.max(0L, totalCount - prevGcCount);
        gcPauseMsDelta = Math.max(0L, totalTime - prevGcTimeMs);
        prevGcCount = totalCount;
        prevGcTimeMs = totalTime;
    }

    public static synchronized int sampleCount() {
        return count;
    }

    public static synchronized double avgFps() {
        if (count == 0) {
            return 0.0D;
        }
        long sum = 0L;
        for (int i = 0; i < count; i++) {
            sum += frameNanos[i];
        }
        return sum <= 0L ? 0.0D : (count * 1_000_000_000.0D) / sum;
    }

    /**
     * 1% low FPS computed from the slowest {@code ceil(count / 100.0)} frames in the
     * rolling buffer. Returns {@code 0.0D} (unavailable) when fewer than
     * {@link #MIN_ONE_PERCENT_SAMPLES} samples have been collected.
     */
    public static synchronized double onePercentLowFps() {
        if (count < MIN_ONE_PERCENT_SAMPLES) {
            return 0.0D;
        }
        System.arraycopy(frameNanos, 0, scratch, 0, count);
        Arrays.sort(scratch, 0, count);
        int tailCount = (count + 99) / 100;
        long tailSum = 0L;
        for (int i = count - tailCount; i < count; i++) {
            tailSum += scratch[i];
        }
        return tailSum <= 0L ? 0.0D : (tailCount * 1_000_000_000.0D) / tailSum;
    }

    public static synchronized double maxSpikeMs() {
        long max = 0L;
        for (int i = 0; i < count; i++) {
            if (frameNanos[i] > max) {
                max = frameNanos[i];
            }
        }
        return max / 1_000_000.0D;
    }

    public static synchronized double lastChunkPassMs() {
        return lastChunkPassNs / 1_000_000.0D;
    }

    public static synchronized int chunkPassesPerSec() {
        return chunkPassesPerSec;
    }

    public static synchronized int chunkCapsPerSec() {
        return chunkCapsPerSec;
    }

    public static synchronized int spriteSkippedPerSec() {
        return spriteSkippedPerSec;
    }

    public static synchronized int spriteTotalPerSec() {
        return spriteTotalPerSec;
    }

    public static long usedHeapMb() {
        return usedHeapMb;
    }

    public static long maxHeapMb() {
        return maxHeapMb;
    }

    public static long gcCountDelta() {
        return gcCountDelta;
    }

    public static long gcPauseMsDelta() {
        return gcPauseMsDelta;
    }

    public static synchronized void reset() {
        Arrays.fill(frameNanos, 0L);
        cursor = 0;
        count = 0;
        lastFrameStamp = 0L;
        lastSecondMs = 0L;
        chunkPasses = 0;
        chunkBudgetCaps = 0;
        lastChunkPassNs = 0L;
        spriteTotal = 0;
        spriteSkipped = 0;
        chunkPassesPerSec = 0;
        chunkCapsPerSec = 0;
        spriteTotalPerSec = 0;
        spriteSkippedPerSec = 0;
        gcCountDelta = 0L;
        gcPauseMsDelta = 0L;
    }

    public static String summaryLine() {
        int n = sampleCount();
        double low = onePercentLowFps();
        String lowStr = low > 0.0D ? String.format(Locale.ROOT, "%.0f", low) : "--";
        return String.format(Locale.ROOT,
            "FPS %.0f (1%% %s, max %.1fms, n=%d/%d) | Chunks %d/s (cap %d) | Sprites -%d/%d | Heap %d/%dMB (GC %d/%dms)",
            avgFps(), lowStr, maxSpikeMs(), n, RING_SIZE,
            chunkPassesPerSec(), chunkCapsPerSec(),
            spriteSkippedPerSec(), spriteTotalPerSec(),
            usedHeapMb(), maxHeapMb(), gcCountDelta(), gcPauseMsDelta());
    }
}
