package dev.aether.module.setting;

/**
 * Slider bounds for numeric settings.
 * Holds min, max, and step values for range-constrained settings.
 */
public final class Range {
    public final int min;
    public final int max;
    public final int step;

    public Range(int min, int max, int step) {
        this.min = min;
        this.max = max;
        this.step = step;
    }
}