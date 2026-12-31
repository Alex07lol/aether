package dev.aether.fabric.studio.blur;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Manages user-created Tekno's Blur {@code .cfg} configurations under {@code <gameDir>/aether/blur/configs/}.
 * Never ships Aether-curated presets; new configs begin from upstream Blur defaults.
 */
public final class BlurConfigStore {

    private BlurConfigStore() {}

    public static File configsDir(File gameDir) {
        File base = gameDir != null ? new File(gameDir, "aether") : new File("aether");
        File dir = new File(new File(base, "blur"), "configs");
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    public static List<String> listNames(File gameDir) {
        File dir = configsDir(gameDir);
        File[] files = dir.listFiles((d, name) -> name.endsWith(".cfg"));
        if (files == null || files.length == 0) return Collections.emptyList();
        List<String> out = new ArrayList<String>();
        for (File f : files) {
            out.add(f.getName().substring(0, f.getName().length() - 4));
        }
        Collections.sort(out, String.CASE_INSENSITIVE_ORDER);
        return out;
    }

    public static File fileFor(File gameDir, String name) {
        String safe = sanitizeName(name);
        return new File(configsDir(gameDir), safe + ".cfg");
    }

    public static String sanitizeName(String raw) {
        if (raw == null || raw.trim().isEmpty()) return "untitled";
        return raw.trim().replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    public static BlurConfig load(File gameDir, String name) throws IOException {
        File f = fileFor(gameDir, name);
        if (!f.isFile()) throw new IOException("Configuration not found: " + name);
        String text = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        return BlurConfig.parse(text);
    }

    public static void save(File gameDir, String name, BlurConfig config) throws IOException {
        File f = fileFor(gameDir, name);
        String text = config.generateConfigString(false);
        Files.write(f.toPath(), text.getBytes(StandardCharsets.UTF_8));
    }

    public static void saveRaw(File gameDir, String name, String rawText) throws IOException {
        File f = fileFor(gameDir, name);
        Files.write(f.toPath(), (rawText != null ? rawText : "").getBytes(StandardCharsets.UTF_8));
    }

    public static String readRaw(File gameDir, String name) throws IOException {
        File f = fileFor(gameDir, name);
        if (!f.isFile()) return "";
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    public static String createBlank(File gameDir, String requestedName) throws IOException {
        String base = sanitizeName(requestedName);
        String candidate = base;
        int i = 2;
        while (fileFor(gameDir, candidate).exists()) {
            candidate = base + "-" + i++;
        }
        save(gameDir, candidate, new BlurConfig());
        return candidate;
    }

    public static String duplicate(File gameDir, String sourceName) throws IOException {
        BlurConfig src = load(gameDir, sourceName);
        String copyName = sanitizeName(sourceName) + "-copy";
        String candidate = copyName;
        int i = 2;
        while (fileFor(gameDir, candidate).exists()) {
            candidate = copyName + "-" + i++;
        }
        save(gameDir, candidate, src);
        return candidate;
    }

    public static boolean rename(File gameDir, String oldName, String newName) {
        File oldF = fileFor(gameDir, oldName);
        File newF = fileFor(gameDir, newName);
        if (!oldF.isFile() || newF.exists()) return false;
        return oldF.renameTo(newF);
    }

    public static boolean delete(File gameDir, String name) {
        File f = fileFor(gameDir, name);
        return f.isFile() && f.delete();
    }

    public static String importFile(File gameDir, File externalCfg) throws IOException {
        if (externalCfg == null || !externalCfg.isFile()) {
            throw new IOException("Config file does not exist");
        }
        String raw = new String(Files.readAllBytes(externalCfg.toPath()), StandardCharsets.UTF_8);
        BlurConfig parsed = BlurConfig.parse(raw);
        String base = sanitizeName(externalCfg.getName().replaceFirst("\\.cfg$", ""));
        String candidate = base;
        int i = 2;
        while (fileFor(gameDir, candidate).exists()) {
            candidate = base + "-" + i++;
        }
        save(gameDir, candidate, parsed);
        return candidate;
    }
}
