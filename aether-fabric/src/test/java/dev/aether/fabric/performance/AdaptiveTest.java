package dev.aether.fabric.performance;

public final class AdaptiveTest {
    public static void main(String[] args) {
        FramePressure p = new FramePressure();
        long t = 1;
        p.frame(t, 60);
        for (int i = 0; i < 40; i++) p.frame(t += 25000000L, 60);
        if (p.level() != 1) throw new AssertionError("pressure");
        for (int i = 0; i < 300; i++) p.frame(t += 10000000L, 60);
        if (p.level() != 0) throw new AssertionError("recovery");
        p.frame(t += 800000000L, 60);
        if (p.level() != 0) throw new AssertionError("pause");
    }
}
