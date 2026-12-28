package dev.aether.fabric.performance;

import java.util.Arrays;
import java.util.Locale;

/** Intervals are in nanoseconds. Calculate only after the sampling window closes. */
public final class FrameReport {
    public final double fps, low, median, p95, p99, worst;
    public final int spikes;

    public FrameReport(long[] samples, int count) {
        if (count <= 0 || count > samples.length) throw new IllegalArgumentException("Frame count");
        long[] sorted = Arrays.copyOf(samples, count);
        Arrays.sort(sorted);
        if (sorted[0] <= 0) throw new IllegalArgumentException("Frame interval");
        double sum = 0, slow = 0;
        int stutters = 0, tail = (count + 99) / 100;
        for (int i = 0; i < count; i++) {
            sum += sorted[i];
            if (i >= count - tail) slow += sorted[i];
            if (sorted[i] > 50000000L) stutters++;
        }
        fps = count * 1e9 / sum;
        low = tail * 1e9 / slow;
        median = sorted[(count-1)/2] / 1e6;
        p95 = sorted[count - 1 - count/20] / 1e6;
        p99 = sorted[count - 1 - count/100] / 1e6;
        worst = sorted[count-1] / 1e6;
        spikes = stutters;
    }

    public String summary() {
        return String.format(Locale.ROOT,
                "fps=%.2f low1=%.2f p50=%.3f p95=%.3f p99=%.3f max=%.3f ms over50ms=%d",
                fps,low,median,p95,p99,worst,spikes);
    }
}
