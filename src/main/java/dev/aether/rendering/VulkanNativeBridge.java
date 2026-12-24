package dev.aether.rendering;

/**
 * JNI bridge to the native Vulkan library.
 * <p>
 * This class declares the native methods that the Aether native Vulkan library provides.
 * The library must be loaded via {@link NativeLoader#loadIntoJvm(java.nio.file.Path)} before
 * any method is called; the methods will throw {@link UnsatisfiedLinkError} otherwise.
 * <p>
 * The native library exports three functions:
 * <ul>
 *   <li>{@code Java_dev_aether_rendering_VulkanNativeBridge_probe} — creates a Vulkan instance,
 *       enumerates physical devices, returns 1 on success.</li>
 *   <li>{@code Java_dev_aether_rendering_VulkanNativeBridge_deviceName} — returns the GPU name.</li>
 *   <li>{@code Java_dev_aether_rendering_VulkanNativeBridge_version} — returns the SDK version.</li>
 * </ul>
 */
public final class VulkanNativeBridge {

    private VulkanNativeBridge() {
    }

    /** Creates a Vulkan instance and enumerates physical devices. Returns 1 on success, 0 on failure. */
    public static native int probe();

    /** Returns the name of the first physical device found, or empty string on failure. */
    public static native String deviceName();

    /** Returns the Vulkan SDK version string, or empty string on failure. */
    public static native String version();

    /** True once the native library has been loaded into the JVM. */
    public static volatile boolean loaded = false;
}