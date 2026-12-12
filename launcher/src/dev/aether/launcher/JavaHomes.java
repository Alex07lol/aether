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
 * Detects the Java installations this machine can start the game with.
 *
 * <p>Every modern JDK writes a {@code release} file next to {@code bin/} holding {@code JAVA_VERSION}
 * and {@code OS_ARCH}, so detection is a filesystem walk: no JVM is spawned just to ask its version.</p>
 */
public final class JavaHomes {

    private JavaHomes() {
    }

    /** One Java installation. */
    public static final class Java {
        public final Path home;
        public final int major;
        public final String version;
        public final String arch;

        Java(Path home, int major, String version, String arch) {
            this.home = home;
            this.major = major;
            this.version = version;
            this.arch = arch;
        }

        public Path executable() {
            String name = isWindows() ? "java.exe" : "java";
            return home.resolve("bin").resolve(name);
        }

        public boolean usable() {
            return Files.isRegularFile(executable());
        }

        public String label() {
            return "Java " + major + "  ·  " + version + (arch.isEmpty() ? "" : "  ·  " + arch);
        }

        @Override
        public String toString() {
            return label();
        }
    }

    /** Every runtime in a standard place, in a stable order, de-duplicated. */
    public static List<Java> detect() {
        Set<String> seen = new LinkedHashSet<>();
        List<Path> homes = new ArrayList<>();

        add(homes, System.getenv("JAVA_HOME"));
        add(homes, parentOf(System.getenv("AETHER_JAVA")));
        add(homes, System.getProperty("java.home"));

        for (Path root : roots()) {
            scan(homes, root);
        }
        for (String entry : System.getenv().getOrDefault("PATH", "").split(java.io.File.pathSeparator)) {
            if (entry.trim().isEmpty()) {
                continue;
            }
            Path bin = Paths.get(entry.trim());
            if (Files.isRegularFile(bin.resolve(isWindows() ? "java.exe" : "java"))) {
                add(homes, bin.getParent());
            }
        }

        List<Java> runtimes = new ArrayList<>();
        for (Path home : homes) {
            Path normalized = home.toAbsolutePath().normalize();
            if (!seen.add(normalized.toString().toLowerCase(Locale.ROOT))) {
                continue;
            }
            Java runtime = read(normalized);
            if (runtime != null && runtime.usable() && runtime.major >= 17) {
                runtimes.add(runtime);
            }
        }
        return runtimes;
    }

    /** The newest runtime, preferring one at least as new as {@code minimum}. */
    public static Java best(List<Java> runtimes, int minimum) {
        if (runtimes.isEmpty()) {
            return null;
        }
        Java best = runtimes.get(0);
        for (Java candidate : runtimes) {
            boolean better = candidate.major > best.major
                || (candidate.major == best.major && candidate.version.compareTo(best.version) > 0);
            if (better) {
                best = candidate;
            }
        }
        if (best.major < minimum) {
            for (Java candidate : runtimes) {
                if (candidate.major >= minimum) {
                    return candidate;
                }
            }
        }
        return best;
    }

    /** Reads a runtime's {@code release} file, or returns null when the layout is not a JDK/JRE. */
    static Java read(Path home) {
        if (home == null) {
            return null;
        }
        Path release = home.resolve("release");
        if (!Files.isRegularFile(release)) {
            // Some JRE 8 layouts keep release one level up from jre/.
            Path sibling = home.getParent() == null ? null : home.getParent().resolve("release");
            if (sibling != null && Files.isRegularFile(sibling)) {
                home = home.getParent();
                release = sibling;
            } else {
                return null;
            }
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
        return version == null ? null : new Java(home, majorOf(version), version, arch);
    }

    static int majorOf(String version) {
        String[] parts = version.trim().split("[._+\\-]");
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

    /* ── helpers ─────────────────────────────────────────────────────────── */

    private static void add(List<Path> homes, String path) {
        if (path != null && !path.trim().isEmpty()) {
            homes.add(Paths.get(path.trim()));
        }
    }

    private static void add(List<Path> homes, Path path) {
        if (path != null) {
            homes.add(path);
        }
    }

    private static Path parentOf(String executable) {
        if (executable == null || executable.trim().isEmpty()) {
            return null;
        }
        Path bin = Paths.get(executable.trim()).getParent();
        return bin == null ? null : bin.getParent();
    }

    private static List<Path> roots() {
        List<Path> roots = new ArrayList<>();
        if (isWindows()) {
            String programFiles = System.getenv().getOrDefault("ProgramFiles", "C:\\Program Files");
            String programFilesX86 = System.getenv().getOrDefault("ProgramFiles(x86)", "C:\\Program Files (x86)");
            roots.add(Paths.get(programFiles, "Eclipse Adoptium"));
            roots.add(Paths.get(programFiles, "AdoptOpenJDK"));
            roots.add(Paths.get(programFiles, "Java"));
            roots.add(Paths.get(programFiles, "Microsoft"));
            roots.add(Paths.get(programFiles, "Zulu"));
            roots.add(Paths.get(programFiles, "BellSoft"));
            roots.add(Paths.get(programFiles, "Amazon Corretto"));
            roots.add(Paths.get(programFilesX86, "Java"));
        } else if (isMac()) {
            roots.add(Paths.get("/Library/Java/JavaVirtualMachines"));
        } else {
            roots.add(Paths.get("/usr/lib/jvm"));
            roots.add(Paths.get("/usr/java"));
        }
        return roots;
    }

    private static void scan(List<Path> homes, Path root) {
        if (root == null || !Files.isDirectory(root)) {
            return;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(root)) {
            for (Path entry : entries) {
                if (!Files.isDirectory(entry)) {
                    continue;
                }
                Path nested = entry.resolve("Contents").resolve("Home");
                homes.add(Files.isRegularFile(nested.resolve("release")) ? nested : entry);
            }
        } catch (IOException unreadable) {
            // A root we cannot list contributes nothing.
        }
    }

    private static String unquote(String value) {
        if (value.length() >= 2 && value.startsWith("\"") && value.endsWith("\"")) {
            return value.substring(1, value.length() - 1);
        }
        return value;
    }

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("mac");
    }
}
