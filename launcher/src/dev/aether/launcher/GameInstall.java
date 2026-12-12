package dev.aether.launcher;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The game directory the launcher starts: a self-contained Aether install with {@code lib/},
 * {@code assets/}, {@code natives/} and {@code mods/} next to the launcher jar.
 */
public final class GameInstall {

    public final Path dir;

    public GameInstall(Path dir) {
        this.dir = dir;
    }

    /** Problems that stop the game from starting at all. */
    public List<String> problems() {
        List<String> problems = new ArrayList<>();
        if (!Files.isDirectory(dir)) {
            problems.add("Game folder does not exist: " + dir);
            return problems;
        }
        if (countJars(dir.resolve("lib")) == 0) {
            problems.add("lib/ is empty â€” the runtime jars are missing.");
        } else {
            if (!hasFileStartingWith(dir.resolve("lib"), "minecraft-")) {
                problems.add("lib/ has no minecraft-*.jar.");
            }
            if (!hasFileStartingWith(dir.resolve("lib"), "fabric-loader")) {
                problems.add("lib/ has no fabric-loader jar.");
            }
        }
        if (!Files.isRegularFile(dir.resolve("assets").resolve("indexes").resolve("1.8.json"))) {
            problems.add("assets/indexes/1.8.json is missing.");
        }
        if (countNativeLibs(dir.resolve("natives")) == 0) {
            problems.add("natives/ has no LWJGL native libraries.");
        }
        return problems;
    }

    /** Things that still start but mean the install is not what it should be. */
    public List<String> warnings() {
        List<String> warnings = new ArrayList<>();
        if (modCount() == 0) {
            warnings.add("mods/ is empty â€” Aether will not load.");
        } else if (aetherMod() == null) {
            warnings.add("mods/ has no aether-fabric jar.");
        }
        int objects = countFiles(dir.resolve("assets").resolve("objects"));
        if (objects > 0 && objects < 100) {
            warnings.add("Only " + objects + " asset objects; sounds and language files may be missing.");
        }
        return warnings;
    }

    public int modCount() {
        return countJars(dir.resolve("mods"));
    }

    /** @return the Aether mod jar present in mods/, or null. */
    public Path aetherMod() {
        Path mods = dir.resolve("mods");
        if (!Files.isDirectory(mods)) {
            return null;
        }
        try (DirectoryStream<Path> jars = Files.newDirectoryStream(mods, "aether-fabric*.jar")) {
            for (Path jar : jars) {
                return jar;
            }
        } catch (IOException unreadable) {
            return null;
        }
        return null;
    }

    /** Selects a renderer profile, parking mods known to call unsupported LWJGL GL APIs under Astatine. */
    public String selectRenderer(String renderer) throws IOException {
        boolean vulkan = "vulkan".equalsIgnoreCase(renderer);
        Path parked = dir.resolve("mods-disabled");
        Files.createDirectories(parked);
        Path active = singleAstatine(dir.resolve("mods"));
        Path inactive = singleAstatine(parked);
        if (active != null && inactive != null) throw new IOException("Multiple Astatine jars found; remove the duplicate before switching renderers.");
        Path current = active != null ? active : inactive;
        if (vulkan && current == null) throw new IOException("Vulkan renderer files are not installed. Repair the launcher installation first.");
        if (current != null) {
            Path target = dir.resolve(vulkan ? "mods" : "mods-disabled").resolve(current.getFileName());
            if (!current.equals(target)) Files.move(current, target);
        }
        moveProfileMods("oneconfig-*.jar", false);
        moveProfileMods("polycompose-*.jar", false);
        return vulkan ? "Vulkan (Astatine)" : "OpenGL";
    }

    private void moveProfileMods(String pattern, boolean enable) throws IOException {
        Path loaded = dir.resolve("mods");
        Path parked = dir.resolve("mods-disabled");
        Path from = enable ? parked : loaded;
        Path to = enable ? loaded : parked;
        if (!Files.isDirectory(from)) return;
        try (DirectoryStream<Path> jars = Files.newDirectoryStream(from, pattern)) {
            for (Path jar : jars) {
                Path destination = to.resolve(jar.getFileName());
                if (Files.exists(destination)) throw new IOException("Duplicate renderer profile mod: " + jar.getFileName());
                Files.move(jar, destination);
            }
        }
    }

    private static Path singleAstatine(Path folder) throws IOException {
        if (!Files.isDirectory(folder)) return null;
        Path found = null;
        try (DirectoryStream<Path> jars = Files.newDirectoryStream(folder, "astatine-*.jar")) {
            for (Path jar : jars) {
                if (found != null) throw new IOException("Multiple Astatine jars found in " + folder);
                found = jar;
            }
        }
        return found;
    }

    /**
     * Copies the newest built Aether jar from the repository into mods/. Used by the launcher's
     * Repair action after the client has been rebuilt.
     *
     * @return a description of what was copied, or null when no build artifact was found
     */
    public String repairFromBuild(Path repoRoot) {
        Path siblingFabric = repoRoot.getParent() == null ? null : repoRoot.getParent().resolve("aether-fabric");
        Path fabricProject = siblingFabric != null && Files.isDirectory(siblingFabric)
            ? siblingFabric : repoRoot.resolve("aether-fabric");
        Path libs = fabricProject.resolve("build").resolve("libs");
        if (!Files.isDirectory(libs)) {
            return null;
        }
        Path newest = null;
        try (DirectoryStream<Path> jars = Files.newDirectoryStream(libs, "aether-fabric-*.jar")) {
            for (Path jar : jars) {
                String name = jar.getFileName().toString();
                if (name.contains("-sources") || name.contains("-dev")) {
                    continue;
                }
                if (newest == null || Files.getLastModifiedTime(jar).compareTo(Files.getLastModifiedTime(newest)) > 0) {
                    newest = jar;
                }
            }
        } catch (IOException unreadable) {
            return null;
        }
        if (newest == null) {
            return null;
        }
        try {
            Files.createDirectories(dir.resolve("mods"));
            Path target = dir.resolve("mods").resolve(newest.getFileName().toString());
            Files.copy(newest, target, StandardCopyOption.REPLACE_EXISTING);
            return target.getFileName().toString();
        } catch (IOException failed) {
            return null;
        }
    }

    /** @return the newest log file in logs/, or null. */
    public Path latestLog() {
        return dir.resolve("logs").resolve("latest.log");
    }

    /* â”€â”€ counting helpers â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€â”€ */

    private static int countJars(Path directory) {
        return countMatching(directory, "*.jar");
    }

    private static int countFiles(Path directory) {
        return countMatching(directory, "*");
    }

    private static int countMatching(Path directory, String glob) {
        if (directory == null || !Files.isDirectory(directory)) {
            return 0;
        }
        int count = 0;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory, glob)) {
            for (Path ignored : entries) {
                count++;
            }
        } catch (IOException unreadable) {
            return 0;
        }
        return count;
    }

    private static boolean hasFileStartingWith(Path directory, String prefix) {
        if (directory == null || !Files.isDirectory(directory)) {
            return false;
        }
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(directory)) {
            for (Path entry : entries) {
                if (entry.getFileName().toString().toLowerCase(Locale.ROOT).startsWith(prefix.toLowerCase(Locale.ROOT))) {
                    return true;
                }
            }
        } catch (IOException unreadable) {
            return false;
        }
        return false;
    }

    private static int countNativeLibs(Path natives) {
        if (natives == null || !Files.isDirectory(natives)) {
            return 0;
        }
        int count = 0;
        try (DirectoryStream<Path> entries = Files.newDirectoryStream(natives, "*.{dll,so,dylib}")) {
            for (Path ignored : entries) {
                count++;
            }
        } catch (IOException unreadable) {
            return 0;
        }
        return count;
    }
}
