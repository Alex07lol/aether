package dev.aether.launcher;

import java.nio.file.Path;

/**
 * Runtime specification for a profile's Minecraft session.
 * Holds the Java executable path and the game version string.
 */
public final class RuntimeSpec {

    /** Absolute path to the java executable, or null if none was found. */
    public final Path javaExecutable;

    /** The version string Minecraft / Forge expects, e.g. "1.8.9-1890-2557". */
    public final String gameVersion;

    public RuntimeSpec(Path javaExecutable, String gameVersion) {
        this.javaExecutable = javaExecutable;
        this.gameVersion = gameVersion;
    }
}
