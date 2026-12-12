package dev.aether.fabric.graphics;

/**
 * Pure motion-blur weight math, independent of Minecraft so it can be reasoned about (and tested)
 * without a game instance. Ported from the proven 1.8.9 Fabric client implementation
 * (luka-client, motionblur-ornithe, GPL-3.0): the weights apply as-is at a reference frame rate
 * and are rescaled by real frame time, so the fade takes the same wall-clock time at 60 or 600 FPS.
 */
public final class AlphaMath {
    /** Frame rate at which a level's weight is applied unscaled. */
    public static final int DEFAULT_REFERENCE_FPS = 240;
    public static final int MIN_REFERENCE_FPS = 60;
    public static final int MAX_REFERENCE_FPS = 1000;
    /** Ceiling for the effective per-frame retention; 1.0 would never fade. */
    public static final double MAX_EFFECTIVE_ALPHA = 0.999;
    public static final double MAX_DT = 0.25;
    public static final double MIN_DT = 0.0001;

    private AlphaMath() {
    }

    /**
     * How much of the previous (already blurred) frame survives one new frame, for a level 1-10.
     * Level 0 is off. Capped blend keeps the smear long but never mushy.
     */
    public static double frameWeight(int level, int mode) {
        int l = clamp(level, 0, 10);
        if (l == 0) {
            return 0.0;
        }
        switch (mode) {
            case 0:
                return 0.69 + 0.03 * l;
            case 1:
                return Math.min(0.99, l / 10.0);
            default:
                return Math.min(0.675, 0.95 * l / 10.0);
        }
    }

    /** {@code weight^(dt * referenceFps)}: the factor kept per blended frame at any frame rate. */
    public static double retention(double weight, double dtSeconds, int referenceFps) {
        double safeWeight = clamp(weight, 0.0, 0.99);
        double safeDt = clamp(dtSeconds, MIN_DT, MAX_DT);
        return Math.min(MAX_EFFECTIVE_ALPHA, Math.pow(safeWeight, safeDt * referenceFps(referenceFps)));
    }

    public static int referenceFps(int fps) {
        return clamp(fps, MIN_REFERENCE_FPS, MAX_REFERENCE_FPS);
    }

    /** The seconds one blended frame stands for when no real frame time is known. */
    public static double referenceDt(int referenceFps, int frameSkip) {
        return clamp(frameSkip, 1, 10) / (double) referenceFps(referenceFps);
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clamp(double value, double min, double max) {
        if (Double.isNaN(value)) {
            return min;
        }
        return Math.max(min, Math.min(max, value));
    }
}
