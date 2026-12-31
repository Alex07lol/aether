package dev.aether.fabric.performance;

public final class WorldScaleTest {
    public static void main(String[] args) {
        if (WorldScale.percent(0, 70) != 100 || WorldScale.percent(1, 80) != 90
                || WorldScale.percent(3, 80) != 80 || WorldScale.percent(3, 70) != 70)
            throw new AssertionError("pressure levels");
        if (WorldScale.safePercent(2560, 1440, 80) != 80
                || WorldScale.safePercent(640, 360, 70) != 100
                || WorldScale.safePercent(800, 600, 70) != 80
                || WorldScale.safePercent(0, 0, 70) != 100)
            throw new AssertionError("display floor");
    }
}
