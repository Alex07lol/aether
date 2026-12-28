package dev.aether.fabric.input;

/** Preserve sub-count movement at fractional sensitivity, including direction changes. */
public final class MouseScale {
    private int remainder;
    public int apply(int counts, int percent) {
        long total = (long) counts * Math.max(10, Math.min(300, percent)) + remainder;
        remainder = (int) (total % 100);
        return (int) (total / 100);
    }
    public void clear() { remainder = 0; }
}
