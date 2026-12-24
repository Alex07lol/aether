package dev.aether.launcher;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Build the JVM arguments that start Minecraft with the correct runtime, heap size and safe mode
 * as selected by the user.
 */
public final class LaunchArguments {

    private LaunchArguments() {
    }

    /**
     * Assemble the JVM + game args for a profile's session.
     *
     * @param runtime the Java installation that matches the profile's requirements, or null when
     *     none was found
     * @param heapMb  the recommended heap size in megabytes (may be the fallback if the machine's RAM
     *     cannot be read)
     * @param safeMode  whether the session should start in safe mode
     * @return a non-null, non-empty list of argument strings
     */
    public static List<String> build(RuntimeSpec runtime, int heapMb, boolean safeMode) {
        List<String> result = new ArrayList<String>();
        if (runtime != null && runtime.javaExecutable != null) {
            result.add(runtime.javaExecutable.toAbsolutePath().toString());
        }
        // Basic JVM args
        result.add("-Xms" + MemoryPlan.clamp(heapMb) + "M");
        result.add(MemoryPlan.flag(heapMb));
        if (safeMode) {
            result.add(SafeMode.FLAG);
        }
        // Game args
        result.add(runtime.gameVersion);
        // Generic profile args would go here
        return result;
    }

}

