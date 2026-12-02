package dev.aether.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Map;

public final class JsonConfigStore {
    private static final String SCHEMA = "aether.config.v1";

    private final Path file;

    public JsonConfigStore(Path file) {
        if (file == null) {
            throw new IllegalArgumentException("Config file path is required.");
        }
        this.file = file;
    }

    public boolean exists() {
        return Files.isRegularFile(file);
    }

    public Path file() {
        return file;
    }

    public ConfigDocument load() throws IOException {
        String json = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
        SimpleJsonObject root = SimpleJsonObject.parse(json);
        String schema = root.getString("schema");
        if (!SCHEMA.equals(schema)) {
            throw new IOException("Unsupported Aether config schema: " + schema);
        }
        return ConfigDocument.builder().putAll(root.getObject("values").strings()).build();
    }

    /**
     * Writes the document atomically, keeping the previous file as {@code .bak}.
     * <p>
     * A direct write could leave a half-file behind if the client were killed mid-save, and the
     * loader would then refuse the config it just wrote. Writing a sibling and moving it into place
     * makes the visible file either the old one or the complete new one, and the backup is what a
     * corrupt-file recovery path restores from.
     */
    public void save(ConfigDocument document) throws IOException {
        if (file.getParent() != null) {
            Files.createDirectories(file.getParent());
        }

        SimpleJsonObject root = new SimpleJsonObject();
        root.putString("schema", SCHEMA);
        SimpleJsonObject values = new SimpleJsonObject();
        for (Map.Entry<String, String> entry : document.values().entrySet()) {
            values.putString(entry.getKey(), entry.getValue());
        }
        root.putObject("values", values);

        Path backup = file.resolveSibling(file.getFileName().toString() + ".bak");
        if (Files.isRegularFile(file)) {
            try {
                Files.copy(file, backup, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException ignored) {
                // A failed backup must not block the save; the atomic write still protects the file.
            }
        }
        Path staging = file.resolveSibling(file.getFileName().toString() + ".partial");
        Files.write(staging, root.toPrettyJson().getBytes(StandardCharsets.UTF_8));
        try {
            Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException atomicUnsupported) {
            Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * Loads the config, falling back to the {@code .bak} copy when the main file is unreadable.
     * <p>
     * A corrupt main file is reported rather than replaced: the caller can then tell the player and
     * keep the evidence. This method only answers "can I give you a usable document?"
     */
    public ConfigDocument loadOrRecover() throws IOException {
        try {
            return load();
        } catch (IOException corrupt) {
            Path backup = file.resolveSibling(file.getFileName().toString() + ".bak");
            if (!Files.isRegularFile(backup)) {
                throw corrupt;
            }
            String json = new String(Files.readAllBytes(backup), StandardCharsets.UTF_8);
            SimpleJsonObject root = SimpleJsonObject.parse(json);
            if (!SCHEMA.equals(root.getString("schema"))) {
                throw corrupt;
            }
            return ConfigDocument.builder().putAll(root.getObject("values").strings()).build();
        }
    }
}
