package dev.aether.launcher;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

/**
 * The launcher's single entry point: detect available runtimes, pick the best one for the
 * profile, compute a safe heap size, and invoke the JVM + Minecraft.
 */
public final class Launcher {

    private Launcher() {
    }

    /**
     * Detect runtimes available on this machine and pick the best one for a profile's Minecraft
     * version.
     *
     * @param mcVersion  the Minecraft version the profile targets, e.g. "1.8.9", "1.12.2", "1.20.1"
     * @return a {@link RuntimeSpec} with the selected java executable path and the version string,
     *     or null when no runtime at all can be found
     */
    public static RuntimeSpec selectRuntime(String mcVersion) {
        List<JavaRuntime> runtimes = JavaRuntime.detect();
        if (runtimes.isEmpty()) {
            return null;
        }
        return new RuntimeSpec(
            JavaRuntime.bestFor(mcVersion, runtimes).executable(),
            mcVersion
        );
    }

    /**
     * Recommended heap size in megabytes for a profile: half the machine's physical RAM, clamped to
     * the supported range.
     *
     * @param totalPhysicalMb total physical RAM in megabytes, or 0 when unknown
     * @return the recommended heap size
     */
    public static int recommendHeap(long totalPhysicalMb) {
        return MemoryPlan.recommend(totalPhysicalMb);
    }

    /**
     * Assemble the JVM + game args for a profile's session, without launching anything.
     *
     * @param runtimeSpec  the runtime to use, or null when no runtime was found
     * @param heapMb       the heap size to start with, or the fallback
     * @param safeMode     whether safe mode is requested
     * @return a non-null, non-empty list of argument strings
     */
    public static List<String> buildArgs(RuntimeSpec runtimeSpec, int heapMb, boolean safeMode) {
        return LaunchArguments.build(runtimeSpec, heapMb, safeMode);
    }

    /** Parse a human-readable memory size string into megabytes for later clamping. */
    public static int parseMemoryString(String text) {
        int parsed = MemoryPlan.parseMegabytes(text);
        if (parsed < 0) {
            return MemoryPlan.FALLBACK_MB;
        }
        return parsed;
    }

    /**
     * Build a readable label for a Minecraft version / Java pair, suitable for the launcher's UI.
     *
     * @param mcVersion the Minecraft version, e.g. "1.8.9"
     * @param runtime   the selected {@link JavaRuntime}, or null
     * @return a label like {@code "Java 8 (1.8.0_402, amd64) — 1.8.9"} or the version alone when
     *     no runtime is selected
     */
    public static String buildLabel(String mcVersion, JavaRuntime runtime) {
        if (runtime != null) {
            return runtime.label() + " — " + mcVersion;
        }
        return mcVersion;
    }

    /** @return the system property key that safe mode reads, for reference. */
    public static String safeModeProperty() {
        return SafeMode.PROPERTY;
    }
}

/**
 * A compact value object holding the bits of a runtime that the launcher cares about.
 */
final class RuntimeData {
    final Path javaExecutable;
    final String gameVersion;
    final int majorVersion;

    RuntimeData(JavaRuntime runtime, String gameVersion) {
        this.javaExecutable = runtime != null ? runtime.home() : null;
        this.gameVersion = gameVersion;
        this.majorVersion = runtime != null ? runtime.majorVersion() : 0;
    }
}
