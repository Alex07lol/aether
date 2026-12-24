package dev.aether.video;

/**
 * The game's own video options, as far as Aether exposes them.
 * <p>
 * The interface exists so the video page's model, rows and validation live in core and are unit
 * tested without Minecraft: the Forge adapter supplies the live {@code GameSettings} values while
 * {@link MemoryVideoSettings} stands in for a test. Every setter clamps or ignores a value it cannot
 * represent, so a stale config or a bad click cannot put the game in a state its own options screen
 * could not reach.
 */
public interface VideoSettings {

    int renderDistance();

    void setRenderDistance(int chunks);

    /** The frame-rate cap in frames per second. */
    int maxFramerate();

    void setMaxFramerate(int fps);

    /** 0 = all, 1 = decreased, 2 = minimal - the game's own particle levels. */
    int particles();

    void setParticles(int level);

    /** 0 = off, 1 = fast, 2 = fancy - the game's own cloud levels. */
    int clouds();

    void setClouds(int level);

    boolean smoothLighting();

    void setSmoothLighting(boolean enabled);

    boolean entityShadows();

    void setEntityShadows(boolean enabled);

    /** The brightness/gamma value, 0 to 1. */
    double brightness();

    void setBrightness(double value);

    /** Writes the options to disk, the way the game's own video screen does on close. */
    void save();
}
