package dev.aether.launcher;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * A Java installation the launcher can start Minecraft with, found without running anything.
 * <p>
 * Every modern JDK writes a {@code release} file next to {@code bin/}, holding {@code JAVA_VERSION}
 * and {@code OS_ARCH}. Reading that is enough to know the version and the bitness, so detection is
 * a filesystem walk and works the same on a machine where spawning a JVM just to ask its version
 * would be slow, blocked or noisy.
 * <p>
 * Which runtime a profile needs is the whole point: Forge on 1.7.10/1.8.9 runs on Java 8 and fails
 * on 17, so {@link #bestFor} prefers 8 for those targets and the newest runtime for anything else.
 */
public final class JavaRuntime {

    /** The Java major version a 1.7/1.8 Forge profile needs. */
    public static final int LEGACY_MAJOR = 8;

    private final Path home;
    private final String version;
    private final String osArch;

    private JavaRuntime(Path home, String version, String osArch) {
        this.home = home;
        this.version = version;
        this.osArch = osArch;
    }

    /** @return the runtime at this home, or null when it is not a JDK/JRE layout. */
    public static JavaRuntime read(Path home) {
        if (home == null || !Files.isDirectory(home)) {
            return null;
        }
        Path release = home.resolve("release");
        if (!Files.isRegularFile(release)) {
            return null;
        }
        String version = null;
        String arch = "";
        try {
            for (String line : Files.readAllLines(release, StandardCharsets.UTF_8)) {
                int equals = line.indexOf('=');
                if (equals <= 0) {
                    continue;
                }
                String key = line.substring(0, equals).trim();
                String value = unquote(line.substring(equals + 1).trim());
                if ("JAVA_VERSION".equals(key)) {
                    version = value;
                } else if ("OS_ARCH".equals(key)) {
                    arch = value;
                }
            }
        } catch (IOException unreadable) {
            return null;
        }
        return version == null ? null : new JavaRuntime(home, version, arch);
    }

    /**
     * @return every runtime this machine has in a standard place, in a stable order: JAVA_HOME, the
     *     runtime this build is running on, then the usual install roots
     */
    public static List<JavaRuntime> detect() {
        Set<String> seen = new LinkedHashSet<String>();
        List<JavaRuntime> runtimes = new ArrayList<JavaRuntime>();
        List<Path> homes = new ArrayList<Path>();
        addHome(homes, System.getenv("JAVA_HOME"));
        addHome(homes, System.getProperty("java.home"));
        for (Path root : roots()) {
            scanRoot(homes, root);
        }
        for (Path candidate : homes) {
            String key = candidate.toAbsolutePath().normalize().toString();
            if (!seen.add(key)) {
                continue;
            }
            JavaRuntime runtime = read(candidate);
            if (runtime != null) {
                runtimes.add(runtime);
            }
        }
        return runtimes;
    }

    /**
     * The best of the given runtimes for a Minecraft version.
     *
     * @return null when there are no candidates at all
     */
    public static JavaRuntime bestFor(String minecraftVersion, List<JavaRuntime> candidates) {
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        if (isLegacyTarget(minecraftVersion)) {
            for (JavaRuntime candidate : candidates) {
                if (candidate.majorVersion() == LEGACY_MAJOR) {
                    return candidate;
                }
            }
        }
        JavaRuntime best = candidates.get(0);
        for (JavaRuntime candidate : candidates) {
            if (candidate.majorVersion() > best.majorVersion()) {
                best = candidate;
            }
        }
        return best;
    }

    /** @return true for the 1.7/1.8 profiles whose Forge build only runs on Java 8. */
    public static boolean isLegacyTarget(String minecraftVersion) {
        String version = minecraftVersion == null ? "" : minecraftVersion.trim();
        return version.startsWith("1.7") || version.startsWith("1.8");
    }

    /** @return the major version, e.g. 8 for {@code 1.8.0_402} and 17 for {@code 17.0.1}. */
    public int majorVersion() {
        String trimmed = version.trim();
        if (trimmed.isEmpty()) {
            return 0;
        }
        String[] parts = trimmed.split("[._+\\-]");
        try {
            int first = Integer.parseInt(parts[0]);
            if (first == 1 && parts.length > 1) {
                return Integer.parseInt(parts[1]);
            }
            return first;
        } catch (NumberFormatException notAVersion) {
            return 0;
        }
    }

    public Path home() {
        return home;
    }

    public String version() {
        return version;
    }

    public String osArch() {
        return osArch;
    }

    /** @return the java executable inside this home, whether or not it exists. */
    public Path executable() {
        String name = isWindows() ? "java.exe" : "java";
        return home.resolve("bin").resolve(name);
    }

    /** @return true when the executable this runtime names is actually on disk. */
    public boolean usable() {
        return Files.isRegularFile(executable());
    }

    /** @return a label for the launcher's list, e.g. {@code "Java 8 (1.8.0_402, amd64)"}. */
    public String label() {
        return "Java " + majorVersion() + " (" + version
            + (osArch.isEmpty() ? "" : ", " + osArch) + ")";
    }

    @Override
    public String toString() {
        return label();
    }

    /* ── detection helpers ──────────────────────────────────────────────── */

    private static void addHome(List<Path> homes, String path) {
        if (path == null || path.trim().isEmpty()) {
            return;
        }
        homes.add(Paths.get(path.trim()));
    }

    private static List<Path> roots() {
        List<Path> roots = new ArrayList<Path>();
        if (isWindows()) {
            roots.add(Paths.get("C:\\Program Files\\Java"));
            roots.add(Paths.get("C:\\Program Files (x86)\\Java"));
            roots.add(Paths.get("C:\\Program Files\\Eclipse Adoptium"));
            roots.add(Paths.get("C:\\Program Files\\AdoptOpenJDK"));
            roots.add(Paths.get("C:\\Program Files\\Microsoft"));
        } else if (isMac()) {
            roots.add(Paths.get("/Library/Java/JavaVirtualMachines"));
        } else {
            roots.add(Paths.get("/usr/lib/jvm"));
            roots.add(Paths.get("/usr/java"));
        }
        return roots;
    }

    /** Adds the JDKs one level under a root, plus the macOS {@code Contents/Home} layout. */
    private static void scanRoot(List<Path> homes, Path root) {
        if (root == null || !Files.isDirectory(root)) {
            return;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
            for (Path entry : entries) {
                if (!Files.isDirectory(entry)) {
                    continue;
                }
                Path nested = entry.resolve("Contents").resolve("Home");
                if (Files.isRegularFile(nested.resolve("release"))) {
                    homes.add(nested);
                } else {
                    homes.add(entry);
                }
            }
        } catch (IOException unreadable) {
            // A root we cannot list simply contributes nothing.
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ENGLISH).contains("win");
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ENGLISH).contains("mac");
    }
}
