package dev.aether.video;

/**
 * A {@link VideoSettings} held in memory, with the same clamping the live adapter applies.
 * <p>
 * Used by tests and as the client's default until the Forge adapter supplies the real one, so the
 * video page can be built and driven headlessly.
 */
public final class MemoryVideoSettings implements VideoSettings {

    private int renderDistance = 8;
    private int maxFramerate = 120;
    private int particles = 0;
    private int clouds = 2;
    private boolean smoothLighting = true;
    private boolean entityShadows = true;
    private double brightness = 0.5D;
    private int saved;

    public int renderDistance() {
        return renderDistance;
    }

    public void setRenderDistance(int chunks) {
        this.renderDistance = clamp(chunks, VideoOptions.MIN_RENDER_DISTANCE,
            VideoOptions.MAX_RENDER_DISTANCE);
    }

    public int maxFramerate() {
        return maxFramerate;
    }

    public void setMaxFramerate(int fps) {
        this.maxFramerate = clamp(fps, VideoOptions.MIN_FRAMERATE, VideoOptions.MAX_FRAMERATE);
    }

    public int particles() {
        return particles;
    }

    public void setParticles(int level) {
        this.particles = clamp(level, 0, VideoOptions.PARTICLE_CHOICES.length - 1);
    }

    public int clouds() {
        return clouds;
    }

    public void setClouds(int level) {
        this.clouds = clamp(level, 0, VideoOptions.CLOUD_CHOICES.length - 1);
    }

    public boolean smoothLighting() {
        return smoothLighting;
    }

    public void setSmoothLighting(boolean enabled) {
        this.smoothLighting = enabled;
    }

    public boolean entityShadows() {
        return entityShadows;
    }

    public void setEntityShadows(boolean enabled) {
        this.entityShadows = enabled;
    }

    public double brightness() {
        return brightness;
    }

    public void setBrightness(double value) {
        this.brightness = Math.max(0.0D, Math.min(1.0D, value));
    }

    public void save() {
        this.saved++;
    }

    /** @return how many times {@link #save()} was called, so a test can see the write. */
    public int savedCount() {
        return saved;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
