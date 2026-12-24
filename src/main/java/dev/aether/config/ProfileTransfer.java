package dev.aether.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Import and export of one configuration profile as a text file.
 * <p>
 * A profile file is untrusted input: it arrives from a forum, a friend or a backup, and it is loaded
 * by code that writes into the player's live configuration. So the importer validates before it
 * stores anything - an allow-list of key prefixes only (module state, HUD geometry, theme,
 * preferences, keybinds), bounded lengths and entry count, no control characters - and it never
 * touches the filesystem path the key names suggest. Anything rejected is reported by name, and a
 * file that fails validation leaves the store exactly as it was.
 * <p>
 * Exports are written atomically (a temporary file moved into place) and the previous file is kept
 * as a {@code .bak}, so a failed write cannot destroy the only copy of a player's profile.
 * <p>
 * Account credentials are not part of a profile and cannot be: the client has no credential store,
 * and the allow-list would refuse such a key even if one appeared.
 */
public final class ProfileTransfer {

    /** The suffix a profile file carries, so the page can list what it can import. */
    public static final String FILE_SUFFIX = ".aetherprofile";

    private static final String SCHEMA = "aether.profile.v1";
    private static final int MAX_ENTRIES = 2000;
    private static final int MAX_KEY_LENGTH = 128;
    private static final int MAX_VALUE_LENGTH = 4096;
    private static final int MAX_TEXT_LENGTH = 2 * 1024 * 1024;

    /** Key prefixes a profile may carry. Everything else is refused by name. */
    private static final String[] ALLOWED_PREFIXES = {
        "module.",
        "hud.",
        "theme.",
        "preference.",
        "keybind.",
    };

    /** The outcome of an import. */
    public static final class ImportResult {
        private final boolean imported;
        private final String name;
        private final int entries;
        private final List<String> rejected;
        private final String error;

        private ImportResult(boolean imported, String name, int entries, List<String> rejected, String error) {
            this.imported = imported;
            this.name = name;
            this.entries = entries;
            this.rejected = rejected == null ? new ArrayList<String>() : rejected;
            this.error = error == null ? "" : error;
        }

        static ImportResult success(String name, int entries, List<String> rejected) {
            return new ImportResult(true, name, entries, rejected, "");
        }

        static ImportResult failure(String error) {
            return new ImportResult(false, "", 0, new ArrayList<String>(), error);
        }

        public boolean isImported() {
            return imported;
        }

        /** The name the profile was stored under, which may differ from the one that was asked for. */
        public String name() {
            return name;
        }

        public int entries() {
            return entries;
        }

        public List<String> rejectedKeys() {
            return rejected;
        }

        public String error() {
            return error;
        }

        public String summary() {
            if (!imported) {
                return "Import failed: " + error;
            }
            String base = "Imported " + name + " (" + entries + " values)";
            return rejected.isEmpty() ? base + "." : base + ", skipped " + rejected.size() + " unsupported keys.";
        }
    }

    private ProfileTransfer() {
    }

    /* ── export ─────────────────────────────────────────────────────────── */

    /** @return the profile as a JSON document, or "" when there is no such profile. */
    public static String export(ProfileStore store, String name) {
        if (store == null) {
            return "";
        }
        Map<String, String> snapshot = store.stored(name);
        if (snapshot.isEmpty()) {
            return "";
        }
        SimpleJsonObject root = new SimpleJsonObject();
        root.putString("schema", SCHEMA);
        root.putString("name", name == null ? "" : name);
        SimpleJsonObject values = new SimpleJsonObject();
        for (Map.Entry<String, String> entry : snapshot.entrySet()) {
            values.putString(entry.getKey(), entry.getValue());
        }
        root.putObject("values", values);
        return root.toPrettyJson();
    }

    /**
     * Writes a profile to disk atomically, keeping the previous file as {@code .bak}.
     *
     * @return true when the file was replaced
     */
    public static boolean exportToFile(ProfileStore store, String name, Path file) {
        String text = export(store, name);
        if (text.isEmpty() || file == null) {
            return false;
        }
        try {
            Path parent = file.toAbsolutePath().getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            if (Files.isRegularFile(file)) {
                Files.copy(file, backupOf(file), StandardCopyOption.REPLACE_EXISTING);
            }
            Path staging = file.resolveSibling(file.getFileName().toString() + ".partial");
            Files.write(staging, text.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            } catch (IOException atomicUnsupported) {
                Files.move(staging, file, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (IOException failed) {
            return false;
        }
    }

    /** @return the sibling path used for the previous copy of a file. */
    public static Path backupOf(Path file) {
        return file.resolveSibling(file.getFileName().toString() + ".bak");
    }

    /**
     * Exports a profile into a folder under its own file name, which is what the Profiles page's
     * per-profile Export action does.
     *
     * @return the file written, or null when there was nothing to export or the write failed
     */
    public static Path exportToFolder(ProfileStore store, String name, Path folder) {
        if (store == null || folder == null || name == null) {
            return null;
        }
        Path file = folder.resolve(fileNameFor(name));
        return exportToFile(store, name, file) ? file : null;
    }

    /**
     * @return the file name a profile is exported under. A profile name is text, not a path: every
     *     character that is not a letter or digit becomes a dash, so a name cannot escape the
     *     export folder or name a file outside it.
     */
    public static String fileNameFor(String name) {
        String trimmed = name == null ? "" : name.trim();
        StringBuilder safe = new StringBuilder();
        for (int i = 0; i < trimmed.length() && safe.length() < 48; i++) {
            char c = trimmed.charAt(i);
            safe.append(Character.isLetterOrDigit(c) ? c : '-');
        }
        while (safe.length() > 0 && safe.charAt(safe.length() - 1) == '-') {
            safe.setLength(safe.length() - 1);
        }
        return (safe.length() == 0 ? "profile" : safe.toString()) + FILE_SUFFIX;
    }

    /**
     * @return every profile file in a folder, by file name. A missing folder is empty, not an error:
     *     the page shows its "nothing to import" line the first time it is opened.
     */
    public static List<Path> folderProfiles(Path folder) {
        List<Path> found = new ArrayList<Path>();
        if (folder == null || !Files.isDirectory(folder)) {
            return found;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*" + FILE_SUFFIX)) {
            for (Path path : stream) {
                if (Files.isRegularFile(path)) {
                    found.add(path);
                }
            }
        } catch (IOException unreadable) {
            return found;
        }
        Collections.sort(found, new Comparator<Path>() {
            public int compare(Path left, Path right) {
                return left.getFileName().toString()
                    .compareToIgnoreCase(right.getFileName().toString());
            }
        });
        return found;
    }

    /* ── import ─────────────────────────────────────────────────────────── */

    /** Imports a profile from a file, used by the Profiles page. */
    public static ImportResult importFile(ProfileStore store, Path file, String requestedName) {
        if (file == null || !Files.isRegularFile(file)) {
            return ImportResult.failure("the file does not exist");
        }
        try {
            if (Files.size(file) > MAX_TEXT_LENGTH) {
                return ImportResult.failure("the file is too large to be a profile");
            }
            String text = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            return importText(store, text, requestedName);
        } catch (IOException unreadable) {
            return ImportResult.failure("the file could not be read");
        }
    }

    /**
     * Imports a profile from JSON text.
     *
     * @param requestedName the name to store it under; when blank the name in the file is used, and
     *     either way a free name is chosen when the name is taken
     */
    public static ImportResult importText(ProfileStore store, String json, String requestedName) {
        if (store == null) {
            return ImportResult.failure("no profile store");
        }
        if (json == null || json.trim().isEmpty()) {
            return ImportResult.failure("the file is empty");
        }
        if (json.length() > MAX_TEXT_LENGTH) {
            return ImportResult.failure("the file is too large to be a profile");
        }
        SimpleJsonObject root;
        try {
            root = SimpleJsonObject.parse(json);
        } catch (IOException malformed) {
            return ImportResult.failure("the file is not a valid profile document");
        }
        String schema = root.getString("schema");
        if (!SCHEMA.equals(schema)) {
            return ImportResult.failure("unsupported profile schema: " + (schema == null ? "none" : schema));
        }
        Map<String, String> values;
        try {
            values = root.getObject("values").strings();
        } catch (IOException missing) {
            return ImportResult.failure("the file has no values");
        }
        if (values.size() > MAX_ENTRIES) {
            return ImportResult.failure("the profile has too many values (" + values.size() + ")");
        }

        Map<String, String> accepted = new LinkedHashMap<String, String>();
        List<String> rejected = new ArrayList<String>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (isAllowedKey(entry.getKey()) && isAllowedValue(entry.getValue())) {
                accepted.put(entry.getKey(), entry.getValue());
            } else {
                rejected.add(entry.getKey());
            }
        }
        if (accepted.isEmpty()) {
            return ImportResult.failure("the file contains no Aether settings");
        }

        String base = requestedName == null || requestedName.trim().isEmpty()
            ? root.getString("name") : requestedName;
        String storedName = store.uniqueName(base == null || base.trim().isEmpty() ? "Imported" : base);
        if (!store.saveSnapshot(storedName, accepted)) {
            return ImportResult.failure("the profile could not be stored");
        }
        return ImportResult.success(storedName, accepted.size(), rejected);
    }

    /**
     * @return true when the key is one a profile may carry. The check is an exact prefix plus a
     *     character set: a key cannot escape the config namespace, and a key containing a path
     *     separator or a parent step is refused outright.
     */
    public static boolean isAllowedKey(String key) {
        if (key == null || key.isEmpty() || key.length() > MAX_KEY_LENGTH) {
            return false;
        }
        boolean allowed = false;
        for (String prefix : ALLOWED_PREFIXES) {
            if (key.startsWith(prefix) && key.length() > prefix.length()) {
                allowed = true;
                break;
            }
        }
        if (!allowed) {
            return false;
        }
        if (key.contains("..") || key.contains("/") || key.contains("\\")) {
            return false;
        }
        for (int i = 0; i < key.length(); i++) {
            char c = key.charAt(i);
            if (c < 0x20 || c == 0x7F) {
                return false;
            }
        }
        return true;
    }

    private static boolean isAllowedValue(String value) {
        if (value == null || value.length() > MAX_VALUE_LENGTH) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < 0x20 && c != '\n' && c != '\t') {
                return false;
            }
        }
        return true;
    }
}
