package dev.aether.fabric.graphics;

/**
 * The live state the render hook reads. Written once per client tick from the module settings,
 * read once per frame by {@link BlurRenderer}; the enabled flag is first and volatile so the
 * disabled fast path is a single read and branch.
 */
public final class BlurSettings {
    public static volatile boolean enabled = false;

    /** Blur level 1 (faint) to 10 (long smear); 0 is off. */
    public static volatile int level = 5;

    /** Capped blend: the smear is long but never gets mushy. */
    public static final int MODE_PHOSPHOR = 0;
    public static final int MODE_BLEND = 1;
    public static final int MODE_CAPPED = 2;
    public static volatile int mode = MODE_CAPPED;

    /** The frame rate at which {@link #level}'s weight applies unscaled. */
    public static volatile int referenceFps = AlphaMath.DEFAULT_REFERENCE_FPS;

    private BlurSettings() {
    }
}
