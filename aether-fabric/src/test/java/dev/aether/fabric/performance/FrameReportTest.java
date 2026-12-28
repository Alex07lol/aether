package dev.aether.fabric.performance;

public final class FrameReportTest {
    public static void main(String[] args) {
        long[] t = new long[200];
        java.util.Arrays.fill(t, 10000000L);
        t[0] = 100000000L;
        t[1] = 60000000L;
        FrameReport r = new FrameReport(t, t.length);
        if (r.spikes != 2 || r.low != 12.5 || r.p99 != 10 || r.worst != 100
                || Math.abs(r.fps - 200000.0/2140) > .0001 || t[0] != 100000000L)
            throw new AssertionError(r.summary());
        if (new FrameReport(new long[]{20000000L},1).fps != 50) throw new AssertionError();
    }
}
