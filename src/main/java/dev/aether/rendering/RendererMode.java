package dev.aether.rendering;

/**
 * Which graphics backend Aether should use.
 * <p>
 * Two choices, not three: an "Automatic" option is only honest once a backend can be probed and
 * switched without losing the player's session, and that is not something this build can promise.
 * Every switch reports {@link #requiresRestart()} so the UI can say so plainly instead of appearing
 * to change something that only takes effect next launch.
 * <p>
 * OpenGL is the default and the fallback. Vulkan is offered as a choice, and
 * {@link RendererManager} only honours it when a real backend is present - see
 * {@link RendererCapabilities}.
 */
public enum RendererMode {

    /** Minecraft's own OpenGL path. Always available, always the fallback. */
    OPENGL("OpenGL", "The stable renderer. Works with every Forge mod and every GPU."),

    /**
     * The Vulkan backend. Selecting it does not by itself make Vulkan work: the native renderer has
     * to be present and pass its own initialisation, and {@link RendererManager} falls back to
     * OpenGL with a diagnostic when it is not.
     */
    VULKAN("Vulkan", "The alternative renderer. Requires a Vulkan 1.2 device and the Aether native runtime.");

    private final String displayName;
    private final String description;

    RendererMode(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }

    public String displayName() {
        return displayName;
    }

    public String description() {
        return description;
    }

    /** A backend switch cannot happen inside a live world without tearing down the context. */
    public boolean requiresRestart() {
        return true;
    }

    /** Reads a stored mode; anything unrecognised is OpenGL, which is always safe. */
    public static RendererMode fromKey(String value) {
        if (value != null) {
            String trimmed = value.trim();
            for (RendererMode mode : values()) {
                if (mode.name().equalsIgnoreCase(trimmed)) {
                    return mode;
                }
            }
        }
        return OPENGL;
    }
}
