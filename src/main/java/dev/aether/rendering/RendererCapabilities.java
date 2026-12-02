package dev.aether.rendering;

/**
 * What a backend can actually do on this machine - not what it is hoped to do.
 * <p>
 * The type exists so the UI and the launch path can ask one question ("is Vulkan usable here?") and
 * get a truthful answer with a reason, instead of inferring capability from the preference being
 * set. A capability object is produced by a probe; in this build the Vulkan probe reports the native
 * renderer as absent, which is a fact, not a placeholder.
 */
public final class RendererCapabilities {

    /** Why a backend is or is not usable. */
    public enum Reason {
        /** The backend is the built-in OpenGL path. */
        BUILT_IN,
        /** The native renderer is not part of this build. */
        NATIVE_RENDERER_NOT_BUNDLED,
        /** No Vulkan loader was found on this system. */
        VULKAN_LOADER_MISSING,
        /** The loader exists but exposes no Vulkan 1.2 device. */
        VULKAN_DEVICE_UNSUPPORTED,
        /** The native library the renderer needs is missing. */
        NATIVE_LIBRARY_MISSING,
        /** The native library failed its integrity check. */
        NATIVE_LIBRARY_CORRUPT,
        /** An earlier initialisation failed; the client will not retry without permission. */
        DISABLED_AFTER_FAILURE,
        /** Initialisation could be attempted but has not been tried in this session. */
        NOT_PROBED
    }

    private final RendererMode mode;
    private final boolean available;
    private final Reason reason;
    private final String apiVersion;
    private final String deviceName;
    private final String detail;

    private RendererCapabilities(RendererMode mode, boolean available, Reason reason,
                                 String apiVersion, String deviceName, String detail) {
        this.mode = mode;
        this.available = available;
        this.reason = reason;
        this.apiVersion = apiVersion == null ? "" : apiVersion;
        this.deviceName = deviceName == null ? "" : deviceName;
        this.detail = detail == null ? "" : detail;
    }

    public static RendererCapabilities openGl(String apiVersion, String deviceName) {
        return new RendererCapabilities(RendererMode.OPENGL, true, Reason.BUILT_IN,
            apiVersion, deviceName, "Minecraft's OpenGL path is active.");
    }

    public static RendererCapabilities unavailable(RendererMode mode, Reason reason, String detail) {
        return new RendererCapabilities(mode, false, reason, "", "", detail);
    }

    public static RendererCapabilities available(RendererMode mode, String apiVersion,
                                                 String deviceName, String detail) {
        return new RendererCapabilities(mode, true, Reason.NOT_PROBED, apiVersion, deviceName, detail);
    }

    public RendererMode mode() {
        return mode;
    }

    public boolean isAvailable() {
        return available;
    }

    public Reason reason() {
        return reason;
    }

    public String apiVersion() {
        return apiVersion;
    }

    public String deviceName() {
        return deviceName;
    }

    public String detail() {
        return detail;
    }

    /**
     * @return the one line the settings row shows. It never claims success it cannot see: an
     *     unavailable backend says why.
     */
    public String summary() {
        String device = deviceName.isEmpty() ? "" : " (" + deviceName + ")";
        String version = apiVersion.isEmpty() ? "" : " " + apiVersion;
        if (mode == RendererMode.OPENGL) {
            return "Available" + version + device;
        }
        return available ? "Available" + version + device : "Unavailable - " + reasonText();
    }

    /** @return the player-facing explanation of the reason code. */
    public String reasonText() {
        switch (reason) {
            case BUILT_IN:
                return "built in";
            case NATIVE_RENDERER_NOT_BUNDLED:
                return "this build ships no Vulkan renderer";
            case VULKAN_LOADER_MISSING:
                return "no Vulkan loader found on this system";
            case VULKAN_DEVICE_UNSUPPORTED:
                return "no Vulkan 1.2 device reported";
            case NATIVE_LIBRARY_MISSING:
                return "the renderer library is missing";
            case NATIVE_LIBRARY_CORRUPT:
                return "the renderer library failed verification";
            case DISABLED_AFTER_FAILURE:
                return "disabled after an earlier failure";
            case NOT_PROBED:
            default:
                return detail.isEmpty() ? "not probed" : detail;
        }
    }

    @Override
    public String toString() {
        return mode.displayName() + ": " + summary();
    }
}
