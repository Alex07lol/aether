package dev.aether.rendering;

import dev.aether.config.ConfigDocument;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * One place that decides which backend the client runs, and what happens when the chosen one fails.
 * <p>
 * Three rules shape this class:
 * <ul>
 *   <li><b>OpenGL is never lost.</b> It is the built-in backend and the fallback; a Vulkan failure
 *       changes which backend is <em>effective</em>, never which one exists.</li>
 *   <li><b>A failure is sticky.</b> Once Vulkan has failed, the client writes that down and starts
 *       on OpenGL next launch. Retrying is an explicit act by the player, which is what stops a
 *       mis-detected GPU from producing a restart loop.</li>
 *   <li><b>Nothing is claimed.</b> {@link #effectiveMode()} is the backend this launch will
 *       initialise; {@link #activeMode()} only answers VULKAN once the backend has reported a
 *       successful init. A preference alone never counts as support.</li>
 * </ul>
 * The manager is Minecraft-free so the launch path, the settings page and the tests all agree.
 */
public final class RendererManager {

    /** The chosen backend. */
    public static final String KEY_MODE = "preference.renderer";
    /** Set once Vulkan has failed; the client then starts on OpenGL until the player clears it. */
    public static final String KEY_VULKAN_DISABLED = "preference.renderer.vulkan_disabled";
    /** How many times Vulkan has failed, for the diagnostics report. */
    public static final String KEY_VULKAN_FAILURES = "preference.renderer.vulkan_failures";

    private final RendererCapabilities openGl;
    private final RendererCapabilities vulkan;
    private final GraphicsDiagnostics diagnostics = new GraphicsDiagnostics();

    private RendererMode requested = RendererMode.OPENGL;
    private boolean vulkanDisabledAfterFailure;
    private int vulkanFailures;
    private boolean vulkanInitialised;

    public RendererManager() {
        this(RendererCapabilities.openGl("", ""), VulkanProbe.probe());
    }

    /**
     * Constructs a manager that probes for the native Vulkan renderer using the given spec and
     * directories. If the spec is null or the native library cannot be verified, falls back to
     * the no-arg probe (which reports NATIVE_RENDERER_NOT_BUNDLED).
     */
    public RendererManager(NativeLibrarySpec spec, java.nio.file.Path resourceDirectory,
                           java.nio.file.Path cacheRoot) {
        this(RendererCapabilities.openGl("", ""), VulkanProbe.probe(spec, resourceDirectory, cacheRoot));
    }

    public RendererManager(RendererCapabilities openGl, RendererCapabilities vulkan) {
        this.openGl = openGl == null ? RendererCapabilities.openGl("", "") : openGl;
        this.vulkan = vulkan == null
            ? RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.NOT_PROBED, "the Vulkan backend was not probed")
            : vulkan;
        diagnostics.info("RENDERER_DEFAULT",
            "OpenGL is the active backend; Vulkan is " + (this.vulkan.isAvailable() ? "available" : "unavailable"));
        diagnostics.info("RENDERER_VULKAN", this.vulkan.summary());
    }

    /* ── persistence ────────────────────────────────────────────────────── */

    public void applyConfig(ConfigDocument document) {
        if (document == null) {
            return;
        }
        this.requested = RendererMode.fromKey(document.get(KEY_MODE, RendererMode.OPENGL.name()));
        this.vulkanDisabledAfterFailure =
            document.getBoolean(KEY_VULKAN_DISABLED, this.vulkanDisabledAfterFailure);
        this.vulkanFailures = parseInt(document.get(KEY_VULKAN_FAILURES, "0"));
        if (this.vulkanDisabledAfterFailure) {
            diagnostics.warn("RENDERER_VULKAN_DISABLED",
                "Vulkan is disabled after an earlier failure; the client will use OpenGL",
                "clear it from Settings > Rendering to try again");
        }
    }

    public void writeConfig(ConfigDocument.Builder builder) {
        if (builder == null) {
            return;
        }
        builder.put(KEY_MODE, this.requested.name());
        if (this.vulkanDisabledAfterFailure) {
            builder.putBoolean(KEY_VULKAN_DISABLED, true);
        }
        if (this.vulkanFailures > 0) {
            builder.put(KEY_VULKAN_FAILURES, String.valueOf(this.vulkanFailures));
        }
    }

    /* ── selection ──────────────────────────────────────────────────────── */

    /** The backend the player chose, whether or not this machine can run it. */
    public RendererMode requestedMode() {
        return requested;
    }

    /** The backend this launch will initialise: Vulkan only when it is available and not latched off. */
    public RendererMode effectiveMode() {
        return shouldAttemptVulkan() ? RendererMode.VULKAN : RendererMode.OPENGL;
    }

    /**
     * The backend that is actually drawing: OpenGL until a Vulkan initialisation has been reported
     * through {@link #recordInitialised(RendererMode)}.
     */
    public RendererMode activeMode() {
        return vulkanInitialised && effectiveMode() == RendererMode.VULKAN
            ? RendererMode.VULKAN : RendererMode.OPENGL;
    }

    /** True when the choice is Vulkan and nothing is known to stop it. */
    public boolean shouldAttemptVulkan() {
        return requested == RendererMode.VULKAN
            && vulkan.isAvailable()
            && !vulkanDisabledAfterFailure;
    }

    /** True when the player asked for Vulkan and will not get it. */
    public boolean fallbackActive() {
        return requested == RendererMode.VULKAN && effectiveMode() == RendererMode.OPENGL;
    }

    /** @return the reason the fallback is active, or "" when it is not. */
    public String fallbackReason() {
        if (!fallbackActive()) {
            return "";
        }
        if (vulkanDisabledAfterFailure) {
            return "Vulkan is disabled after an earlier failure.";
        }
        return "Vulkan is unavailable: " + vulkan.reasonText() + ".";
    }

    /**
     * Records the player's choice.
     *
     * @return true when a restart is needed for the choice to take effect (it always is for a real
     *     backend switch, and never when nothing would change)
     */
    public boolean select(RendererMode mode) {
        RendererMode next = mode == null ? RendererMode.OPENGL : mode;
        boolean changed = next != this.requested;
        this.requested = next;
        if (next == RendererMode.VULKAN && !vulkan.isAvailable()) {
            diagnostics.warn("RENDERER_VULKAN_UNSUPPORTED",
                "Vulkan was selected but cannot run here", vulkan.reasonText());
        }
        return changed && next.requiresRestart();
    }

    public RendererCapabilities capabilities(RendererMode mode) {
        return mode == RendererMode.VULKAN ? vulkan : openGl;
    }

    public RendererCapabilities vulkanCapabilities() {
        return vulkan;
    }

    public boolean isVulkanDisabledAfterFailure() {
        return vulkanDisabledAfterFailure;
    }

    public int vulkanFailures() {
        return vulkanFailures;
    }

    /* ── outcome reporting ──────────────────────────────────────────────── */

    /** The backend reports that it initialised; only then may {@link #effectiveMode()} say Vulkan. */
    public void recordInitialised(RendererMode mode) {
        if (mode == RendererMode.VULKAN) {
            this.vulkanInitialised = true;
            this.vulkanDisabledAfterFailure = false;
            diagnostics.info("RENDERER_VULKAN_READY", "Vulkan reported a successful initialisation");
        }
    }

    public boolean vulkanInitialised() {
        return vulkanInitialised;
    }

    /**
     * Records a Vulkan failure and switches the effective backend back to OpenGL.
     * <p>
     * Persisted as "disabled", so the next launch does not try again on its own: a driver that
     * fails once will usually fail every time, and a client that retries in a loop is a client the
     * player cannot start.
     */
    public void recordFailure(String stage, String message) {
        this.vulkanFailures++;
        this.vulkanDisabledAfterFailure = true;
        this.vulkanInitialised = false;
        diagnostics.error(stage == null ? "RENDERER_VULKAN_FAILED" : stage,
            "Vulkan failed; falling back to OpenGL", message);
    }

    /** The player explicitly asks to try Vulkan again after a failure. */
    public void clearFailure() {
        this.vulkanDisabledAfterFailure = false;
        diagnostics.info("RENDERER_VULKAN_RETRY", "Vulkan failure latch cleared by the player");
    }

    public GraphicsDiagnostics diagnostics() {
        return diagnostics;
    }

    /** Writes the diagnostics next to the config; a failure to write is not an error of its own. */
    public boolean writeDiagnostics(Path file) {
        return diagnostics.writeTo(file);
    }

    /** @return the lines the Settings > Rendering page shows, in order. */
    public List<String> startupSummary() {
        List<String> lines = new ArrayList<String>();
        lines.add("Renderer: " + effectiveMode().displayName());
        if (fallbackActive()) {
            lines.add(fallbackReason());
            lines.add("A restart is needed after changing the renderer.");
        }
        lines.add("OpenGL: " + openGl.summary());
        lines.add("Vulkan: " + vulkan.summary());
        if (vulkanFailures > 0) {
            lines.add("Vulkan failures recorded: " + vulkanFailures);
        }
        return Collections.unmodifiableList(lines);
    }

    /** @return the mode the launcher should put on the command line, for a log line. */
    public String launchDescription() {
        String mode = effectiveMode().displayName();
        if (fallbackActive()) {
            return mode + " (fallback from Vulkan: " + vulkan.reasonText() + ")";
        }
        return mode;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value == null ? "0" : value.trim());
        } catch (NumberFormatException malformed) {
            return 0;
        }
    }

    /** Convenience for the adapter: writes diagnostics and reports whether it happened. */
    public boolean flushDiagnostics(Path folder) {
        if (folder == null) {
            return false;
        }
        try {
            return writeDiagnostics(folder.resolve("aether-graphics.log"));
        } catch (RuntimeException failed) {
            return false;
        }
    }

    /** Whether a diagnostics folder can be written to, so a failure can be reported honestly. */
    public static boolean isWritable(Path folder) {
        return folder != null && java.nio.file.Files.isDirectory(folder)
            && java.nio.file.Files.isWritable(folder);
    }
}
