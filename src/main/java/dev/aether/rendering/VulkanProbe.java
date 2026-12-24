package dev.aether.rendering;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * Asks the machine whether a Vulkan renderer could run here, and answers honestly.
 * <p>
 * The probe is deliberately split in two. {@link #loaderPresent()} answers a real question about
 * this system: does a Vulkan loader library exist where the operating system keeps it. The capability
 * result then adds what this build can actually offer - and since Aether ships no Vulkan backend
 * yet, that answer is "unavailable", with the loader's presence recorded as context rather than
 * dressed up as support.
 * <p>
 * Nothing is loaded, initialised or enumerated: a probe that touched the driver would be a probe
 * that can crash the game before the menu appears, and the whole point of this class is to keep that
 * failure out of the OpenGL path.
 */
public final class VulkanProbe {

    private VulkanProbe() {
    }

    /**
     * @return true when a Vulkan loader library is present in a standard system location. This is
     *     evidence, not capability: a loader plus no device is still no renderer.
     */
    public static boolean loaderPresent() {
        return loaderPath() != null;
    }

    /** @return the loader's path when one was found, otherwise null. */
    public static Path loaderPath() {
        String os = System.getProperty("os.name", "").toLowerCase(java.util.Locale.ENGLISH);
        if (os.contains("win")) {
            String root = System.getenv("SystemRoot");
            if (root != null) {
                Path system32 = Paths.get(root, "System32", "vulkan-1.dll");
                if (Files.isRegularFile(system32)) {
                    return system32;
                }
            }
            String path = System.getenv("PATH");
            if (path != null) {
                for (String entry : path.split(";")) {
                    if (entry.trim().isEmpty()) {
                        continue;
                    }
                    Path candidate = Paths.get(entry.trim(), "vulkan-1.dll");
                    if (Files.isRegularFile(candidate)) {
                        return candidate;
                    }
                }
            }
            return null;
        }
        String[] candidates = {
            "/usr/lib/x86_64-linux-gnu/libvulkan.so.1",
            "/usr/lib/x86_64-linux-gnu/libvulkan.so",
            "/usr/lib64/libvulkan.so.1",
            "/usr/lib/libvulkan.so.1",
            "/usr/local/lib/libvulkan.so.1",
        };
        for (String candidate : candidates) {
            Path file = Paths.get(candidate);
            if (Files.isRegularFile(file)) {
                return file;
            }
        }
        return null;
    }

    /**
     * Probes the Vulkan backend for this build.
     * <p>
     * The order matters for the message the player gets: no loader is a driver-level fact worth
     * knowing, but the reason this build cannot use Vulkan is that it has no renderer to load, so
     * that is what a successful loader still reports.
     */
    public static RendererCapabilities probe() {
        boolean loader = loaderPresent();
        if (!loader) {
            return RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.VULKAN_LOADER_MISSING,
                "install a Vulkan 1.2 capable driver");
        }
        return RendererCapabilities.unavailable(RendererMode.VULKAN,
            RendererCapabilities.Reason.NATIVE_RENDERER_NOT_BUNDLED,
            "the Vulkan loader is present but this build has no native renderer to initialise");
    }

    /**
     * Probes a build that does ship a native renderer: the binary has to verify before the backend
     * may be offered at all.
     *
     * @param spec the published binary, or null when the build ships none
     * @param resourceDirectory where the natives were unpacked
     * @param cacheRoot the client's own extraction folder
     */
    public static RendererCapabilities probe(NativeLibrarySpec spec, Path resourceDirectory, Path cacheRoot) {
        if (spec == null) {
            return probe();
        }
        NativeLoader.Result prepared = NativeLoader.prepare(spec, resourceDirectory, cacheRoot);
        if (!prepared.isReady()) {
            RendererCapabilities.Reason reason = prepared.status() == NativeLoader.Status.CHECKSUM_MISMATCH
                ? RendererCapabilities.Reason.NATIVE_LIBRARY_CORRUPT
                : RendererCapabilities.Reason.NATIVE_LIBRARY_MISSING;
            return RendererCapabilities.unavailable(RendererMode.VULKAN, reason, prepared.message());
        }
        boolean loaded = NativeLoader.loadIntoJvm(prepared.path());
        if (!loaded) {
            return RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.NATIVE_LIBRARY_MISSING,
                "the renderer native library could not be loaded into the JVM");
        }
        VulkanNativeBridge.loaded = true;
        if (!loaderPresent()) {
            return RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.VULKAN_LOADER_MISSING, "no Vulkan loader found");
        }
        int deviceCount = VulkanNativeBridge.probe();
        if (deviceCount < 0) {
            return RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.VULKAN_LOADER_MISSING,
                "the native library could not initialise a Vulkan instance");
        }
        if (deviceCount == 0) {
            return RendererCapabilities.unavailable(RendererMode.VULKAN,
                RendererCapabilities.Reason.VULKAN_LOADER_MISSING,
                "no Vulkan device found");
        }
        String deviceName = VulkanNativeBridge.deviceName();
        String version = VulkanNativeBridge.version();
        return RendererCapabilities.available(RendererMode.VULKAN,
            deviceName.isEmpty() ? "Vulkan device" : deviceName,
            version.isEmpty() ? "" : version,
            "Vulkan native renderer verified; " + deviceCount + " device(s) found");
    }
}
