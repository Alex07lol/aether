package dev.aether.fabric.studio.encode;

/**
 * Built-in Aether Studio render presets covering Live Capture, Cinematic, and Social outputs.
 */
public enum RenderPreset {
    INSTANT_CLIP("Instant Clip", 1920, 1080, 60, 1, 0, true, 18),
    COMPETITIVE("Competitive", 0, 0, 120, 1, 0, true, 17),
    CINEMATIC("Cinematic", 2560, 1440, 60, 1, 32, false, 15),
    HIGH_QUALITY("High Quality 4K", 3840, 2160, 60, 2, 64, false, 14),
    VERTICAL("Vertical 9:16", 1080, 1920, 60, 1, 16, false, 17),
    DISCORD("Discord (25 MB)", 1280, 720, 60, 1, 0, false, 23),
    CUSTOM("Custom", 1920, 1080, 60, 1, 0, true, 16);

    public final String label;
    public final int width;
    public final int height;
    public final int fps;
    public final int supersample;
    public final int temporalSamples;
    public final boolean preferHardware;
    public final int crf;

    RenderPreset(String label, int width, int height, int fps, int supersample,
                 int temporalSamples, boolean preferHardware, int crf) {
        this.label = label;
        this.width = width;
        this.height = height;
        this.fps = fps;
        this.supersample = supersample;
        this.temporalSamples = temporalSamples;
        this.preferHardware = preferHardware;
        this.crf = crf;
    }
}
