package dev.aether.fabric.service;

import java.util.Arrays;

/**
 * Fixed-capacity primitive ring buffer for frametime (ms) and latency (ms) sampling.
 * Zero per-sample allocations; sorting uses a preallocated scratch array.
 */
public final class FrametimeRingBuffer {

    private final double[] samples;
    private final double[] scratch;
    private boolean dirty;
    private int head;
    private int count;
    private double sum;
    private double jitterSum;
    private double lastSample = Double.NaN;

    public FrametimeRingBuffer(int capacity) {
        int cap = Math.max(16, capacity);
        this.samples = new double[cap];
        this.scratch = new double[cap];
    }

    public synchronized void record(double valueMs) {
        if (!Double.isFinite(valueMs) || valueMs < 0.0D) return;
        if (count == samples.length) {
            // Evict the delta between the two oldest samples along with the oldest sample.
            jitterSum = Math.max(0.0D, jitterSum - Math.abs(samples[head] - samples[(head + 1) % samples.length]));
            sum -= samples[head];
        } else {
            count++;
        }
        dirty = true;
        samples[head] = valueMs;
        sum += valueMs;
        if (!Double.isNaN(lastSample)) {
            jitterSum += Math.abs(valueMs - lastSample);
        }
        lastSample = valueMs;
        head = (head + 1) % samples.length;
    }

    public synchronized int count() {
        return count;
    }

    public synchronized double latest() {
        if (count == 0) return 0.0D;
        int idx = (head - 1 + samples.length) % samples.length;
        return samples[idx];
    }

    public synchronized double average() {
        return count == 0 ? 0.0D : sum / count;
    }

    /** Mean absolute consecutive delta (useful for ping jitter). */
    public synchronized double jitter() {
        return count <= 1 ? 0.0D : jitterSum / (count - 1);
    }

    public synchronized double sampleAtAge(int ageIndex) {
        if (ageIndex < 0 || ageIndex >= count) return 0.0D;
        int idx = (head - 1 - ageIndex + samples.length) % samples.length;
        return samples[idx];
    }

    /**
     * Computes percentile (0.0..1.0, e.g. 0.99 for P99, 0.999 for P99.9) over current samples.
     */
    public synchronized double percentile(double p) {
        if (count == 0) return 0.0D;
        sortIfNeeded();
        int idx = (int) Math.ceil(Math.max(0.0D, Math.min(1.0D, p)) * count) - 1;
        idx = Math.max(0, Math.min(count - 1, idx));
        return scratch[idx];
    }

    /**
     * Computes low-FPS percentile (e.g. 0.01 for 1% low, 0.001 for 0.1% low) from
     * the mean of the slowest ceil(count * fraction) frametimes.
     */
    public synchronized double lowFps(double fraction) {
        if (count == 0) return 0.0D;
        sortIfNeeded();
        int tailCount = Math.max(1, (int) Math.ceil(count * fraction));
        double tailSum = 0.0D;
        for (int i = count - tailCount; i < count; i++) {
            tailSum += scratch[i];
        }
        double avgSlowMs = tailSum / tailCount;
        return avgSlowMs > 0.0001D ? 1000.0D / avgSlowMs : 0.0D;
    }

    private void sortIfNeeded() {
        if (!dirty) return;
        System.arraycopy(samples, 0, scratch, 0, count);
        Arrays.sort(scratch, 0, count);
        dirty = false;
    }

    public synchronized void clear() {
        dirty = false;
        head = 0;
        count = 0;
        sum = 0.0D;
        jitterSum = 0.0D;
        lastSample = Double.NaN;
    }
}
