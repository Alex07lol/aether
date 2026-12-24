package dev.aether.config;

import dev.aether.module.ModuleRegistry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Named snapshots of the module configuration: which modules are on and what every setting holds.
 * <p>
 * A profile is stored in the same config document as the live configuration, under
 * {@code profile.<name>.<original key>}, so switching profiles is a matter of capturing the registry
 * through {@link ModuleRegistry#toConfig()} and feeding a saved snapshot back through
 * {@link ModuleRegistry#applyConfig(ConfigDocument)} - the same normalisation path the config file
 * itself uses, which is what keeps a profile from ever restoring an out-of-range value.
 * <p>
 * The theme is not stored separately on purpose: themes are modules, so their enabled state is part
 * of the snapshot and a profile switches the palette with everything else.
 */
public final class ProfileStore {
    private static final String PREFIX = "profile.";
    /**
     * Favourites live under their own prefix on purpose. {@code profile.<name>.<key>} splits on the
     * first dot after the prefix, so a key like {@code profile.favorite.My PvP} would decode as a
     * profile called "favorite".
     */
    private static final String FAVORITE_PREFIX = "profilefav.";
    private static final int MAX_NAME_LENGTH = 32;

    /** Snapshots keyed by the lower-cased profile name, so lookups ignore capitalisation. */
    private final Map<String, Map<String, String>> profiles = new TreeMap<String, Map<String, String>>();

    /** The name as the player typed it, keyed the same way, so the list keeps their spelling. */
    private final Map<String, String> displayNames = new TreeMap<String, String>();

    /** Favourite profile keys, lowercase. A favourite is a list marker, never part of the snapshot. */
    private final Map<String, Boolean> favorites = new TreeMap<String, Boolean>();

    /** Reads every {@code profile.*} value out of the config document, replacing what was held. */
    public void applyConfig(ConfigDocument document) {
        this.profiles.clear();
        this.displayNames.clear();
        this.favorites.clear();
        for (Map.Entry<String, String> entry : document.values().entrySet()) {
            String key = entry.getKey();
            if (key.startsWith(FAVORITE_PREFIX)) {
                if (Boolean.parseBoolean(entry.getValue())) {
                    String name = key.substring(FAVORITE_PREFIX.length());
                    if (!name.isEmpty()) {
                        this.favorites.put(name.toLowerCase(Locale.ENGLISH), Boolean.TRUE);
                    }
                }
                continue;
            }
            if (!key.startsWith(PREFIX)) {
                continue;
            }
            int nameEnd = key.indexOf('.', PREFIX.length());
            if (nameEnd < 0) {
                continue;
            }
            String name = key.substring(PREFIX.length(), nameEnd);
            String nested = key.substring(nameEnd + 1);
            if (name.isEmpty() || nested.isEmpty()) {
                continue;
            }
            String profileKey = name.toLowerCase(Locale.ENGLISH);
            Map<String, String> snapshot = this.profiles.get(profileKey);
            if (snapshot == null) {
                snapshot = new LinkedHashMap<String, String>();
                this.profiles.put(profileKey, snapshot);
                this.displayNames.put(profileKey, name);
            }
            snapshot.put(nested, entry.getValue());
        }
    }

    /** Writes every profile back into the config document being saved. */
    public void writeConfig(ConfigDocument.Builder builder) {
        for (Map.Entry<String, Boolean> favorite : this.favorites.entrySet()) {
            if (!Boolean.TRUE.equals(favorite.getValue())) {
                continue;
            }
            String name = this.displayNames.containsKey(favorite.getKey())
                ? this.displayNames.get(favorite.getKey())
                : favorite.getKey();
            builder.putBoolean(FAVORITE_PREFIX + name, true);
        }
        for (Map.Entry<String, Map<String, String>> profile : this.profiles.entrySet()) {
            String name = this.displayNames.containsKey(profile.getKey())
                ? this.displayNames.get(profile.getKey())
                : profile.getKey();
            for (Map.Entry<String, String> entry : profile.getValue().entrySet()) {
                builder.put(PREFIX + name + "." + entry.getKey(), entry.getValue());
            }
        }
    }

    /** @return the profile names as they were typed, sorted so the list never jumps around. */
    public List<String> names() {
        List<String> names = new ArrayList<String>();
        for (String key : this.profiles.keySet()) {
            names.add(this.displayNames.containsKey(key) ? this.displayNames.get(key) : key);
        }
        Collections.sort(names, new Comparator<String>() {
            public int compare(String a, String b) {
                return a.compareToIgnoreCase(b);
            }
        });
        return Collections.unmodifiableList(names);
    }

    public int size() {
        return this.profiles.size();
    }

    public boolean exists(String name) {
        return this.profiles.containsKey(key(name));
    }

    /** Captures the current state of every registered module and setting under {@code name}. */
    public boolean save(String name, ModuleRegistry modules) {
        String display = sanitize(name);
        if (display.isEmpty() || modules == null) {
            return false;
        }
        Map<String, String> snapshot = new LinkedHashMap<String, String>(modules.toConfig().values());
        if (snapshot.isEmpty()) {
            return false;
        }
        String key = key(display);
        this.profiles.put(key, snapshot);
        this.displayNames.put(key, display);
        return true;
    }

    /**
     * Applies a saved profile through the registry's own config path. Modules that the profile does
     * not mention keep their current state, so a profile saved by an older build cannot silently
     * switch off a module that did not exist yet.
     */
    public boolean apply(String name, ModuleRegistry modules) {
        Map<String, String> snapshot = this.profiles.get(key(name));
        if (snapshot == null || modules == null) {
            return false;
        }
        ConfigDocument.Builder builder = ConfigDocument.builder();
        builder.putAll(snapshot);
        modules.applyConfig(builder.build());
        return true;
    }

    public boolean delete(String name) {
        String key = key(name);
        this.displayNames.remove(key);
        return this.profiles.remove(key) != null;
    }

    /** Reads a saved profile without applying it, mainly so screens can show a summary. */
    public Map<String, String> snapshot(String name) {
        Map<String, String> snapshot = this.profiles.get(key(name));
        return snapshot == null ? Collections.<String, String>emptyMap() : Collections.unmodifiableMap(snapshot);
    }

    /* ── profile management ─────────────────────────────────────────────── */

    public boolean isFavorite(String name) {
        return Boolean.TRUE.equals(this.favorites.get(key(name)));
    }

    /** Marks or unmarks a saved profile; an unknown name is ignored rather than stored. */
    public boolean setFavorite(String name, boolean favorite) {
        String key = key(name);
        if (!this.profiles.containsKey(key)) {
            return false;
        }
        if (favorite) {
            this.favorites.put(key, Boolean.TRUE);
        } else {
            this.favorites.remove(key);
        }
        return true;
    }

    /** @return the favourited profile names as typed, sorted like {@link #names()}. */
    public List<String> favorites() {
        List<String> names = new ArrayList<String>();
        for (String key : this.favorites.keySet()) {
            if (!this.profiles.containsKey(key)) {
                continue;
            }
            names.add(this.displayNames.containsKey(key) ? this.displayNames.get(key) : key);
        }
        Collections.sort(names, new Comparator<String>() {
            public int compare(String a, String b) {
                return a.compareToIgnoreCase(b);
            }
        });
        return Collections.unmodifiableList(names);
    }

    /**
     * Renames a profile in place, keeping its snapshot and its favourite marker.
     *
     * @return false when the source does not exist or the target name is already taken
     */
    public boolean rename(String from, String to) {
        String sourceKey = key(from);
        Map<String, String> snapshot = this.profiles.get(sourceKey);
        String display = sanitize(to);
        if (snapshot == null || display.isEmpty()) {
            return false;
        }
        String targetKey = key(display);
        if (!targetKey.equals(sourceKey) && this.profiles.containsKey(targetKey)) {
            return false;
        }
        this.profiles.remove(sourceKey);
        this.displayNames.remove(sourceKey);
        this.profiles.put(targetKey, snapshot);
        this.displayNames.put(targetKey, display);
        if (this.favorites.remove(sourceKey) != null) {
            this.favorites.put(targetKey, Boolean.TRUE);
        }
        return true;
    }

    /** Copies a snapshot under a new name; the target must be free. */
    public boolean duplicate(String from, String to) {
        Map<String, String> snapshot = this.profiles.get(key(from));
        String display = sanitize(to);
        if (snapshot == null || display.isEmpty()) {
            return false;
        }
        String targetKey = key(display);
        if (this.profiles.containsKey(targetKey)) {
            return false;
        }
        this.profiles.put(targetKey, new LinkedHashMap<String, String>(snapshot));
        this.displayNames.put(targetKey, display);
        if (isFavorite(from)) {
            this.favorites.put(targetKey, Boolean.TRUE);
        }
        return true;
    }

    /**
     * @return {@code base} when it is free, otherwise {@code base 2}, {@code base 3}, ... - what an
     *     import or a duplicate uses so it never overwrites a profile the player already has.
     */
    public String uniqueName(String base) {
        String cleaned = sanitize(base);
        if (cleaned.isEmpty()) {
            cleaned = "Profile";
        }
        if (!exists(cleaned)) {
            return cleaned;
        }
        for (int suffix = 2; suffix < 1000; suffix++) {
            String candidate = sanitize(cleaned + " " + suffix);
            if (!exists(candidate)) {
                return candidate;
            }
        }
        return sanitize(cleaned + " copy");
    }

    /**
     * Stores an arbitrary snapshot (module state, HUD geometry, theme, preferences) under a name.
     * <p>
     * {@link #save(String, ModuleRegistry)} captures the module part only, because that is all the
     * registry knows. A full profile is captured by the client, which can see the HUD, the theme and
     * the preferences too, and handed here.
     */
    public boolean saveSnapshot(String name, Map<String, String> snapshot) {
        String display = sanitize(name);
        if (display.isEmpty() || snapshot == null || snapshot.isEmpty()) {
            return false;
        }
        String key = key(display);
        this.profiles.put(key, new LinkedHashMap<String, String>(snapshot));
        this.displayNames.put(key, display);
        return true;
    }

    /** @return the stored snapshot for a name, for export and for a summary the UI can print. */
    public Map<String, String> stored(String name) {
        Map<String, String> snapshot = this.profiles.get(key(name));
        return snapshot == null ? Collections.<String, String>emptyMap() : snapshot;
    }

    /**
     * Computes which keys a profile would change relative to {@code current}.
     * <p>
     * Returns null when the profile does not exist. Otherwise returns a map of the keys
     * the profile would alter, each mapped to a two-element array {@code [profile value,
     * current value]}; keys the profile does not touch, or whose values already match,
     * are omitted. A current value of null means the key is absent from the live state.
     */
    public Map<String, String[]> diff(String name, Map<String, String> current) {
        Map<String, String> snapshot = this.profiles.get(key(name));
        if (snapshot == null) {
            return null;
        }
        Map<String, String[]> result = new LinkedHashMap<String, String[]>();
        for (Map.Entry<String, String> entry : snapshot.entrySet()) {
            String profileValue = entry.getValue();
            String currentValue = (current == null) ? null : current.get(entry.getKey());
            String left = profileValue == null ? "" : profileValue;
            String right = currentValue == null ? "" : currentValue;
            if (!left.equals(right)) {
                result.put(entry.getKey(), new String[] { left, right });
            }
        }
        return result;
    }

    /** Applies a stored snapshot through the registry's own config path, if it exists. */
    public boolean applyStored(String name, ModuleRegistry modules) {
        return apply(name, modules);
    }

    private static String key(String name) {
        return sanitize(name).toLowerCase(Locale.ENGLISH);
    }

    /** How many modules a saved profile switches on. */
    public int enabledCount(String name) {
        int count = 0;
        for (Map.Entry<String, String> entry : snapshot(name).entrySet()) {
            if (entry.getKey().endsWith(".enabled") && Boolean.parseBoolean(entry.getValue())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Turns a typed name into a config-safe key: no dots (the key layout uses them as separators), no
     * whitespace runs, no control characters, and a length limit so a long paste cannot create an
     * unreadable key.
     */
    public static String sanitize(String rawName) {
        if (rawName == null) {
            return "";
        }
        StringBuilder cleaned = new StringBuilder();
        boolean lastWasSpace = false;
        for (int i = 0; i < rawName.length() && cleaned.length() < MAX_NAME_LENGTH; i++) {
            char c = rawName.charAt(i);
            if (c < ' ') {
                continue;
            }
            if (c == '.') {
                // A dot cannot survive - the key layout uses it as a separator - but it should not
                // glue two words together either, so treat it as a space.
                if (cleaned.length() > 0 && !lastWasSpace) {
                    lastWasSpace = true;
                    cleaned.append(' ');
                }
                continue;
            }
            if (Character.isWhitespace(c)) {
                if (cleaned.length() == 0 || lastWasSpace) {
                    continue;
                }
                lastWasSpace = true;
                cleaned.append(' ');
                continue;
            }
            lastWasSpace = false;
            cleaned.append(c);
        }
        return cleaned.toString().trim();
    }
}
