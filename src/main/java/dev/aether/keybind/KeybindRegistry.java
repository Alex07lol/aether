package dev.aether.keybind;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Every binding Aether owns, in registration order.
 * <p>
 * Before this, a module's key existed only as a number inside its own settings, so nothing could
 * list them, search them, or tell two modules apart when they collided. The registry is the single
 * table: modules keep their {@code Setting} for persistence, and {@link KeybindManager} mirrors it
 * here so the Keybinds page, the command palette and conflict detection all read one source.
 * <p>
 * A binding is never duplicated by id. Rebinding replaces the existing entry's binding and leaves
 * its default alone, which is what "Reset to default" needs.
 */
public final class KeybindRegistry {

    /** One bindable action. */
    public static final class Entry {
        private final String id;
        private final String label;
        private final String category;
        private final KeybindBinding defaultBinding;
        private KeybindBinding binding;

        Entry(String id, String label, String category, KeybindBinding defaultBinding) {
            this.id = id;
            this.label = label;
            this.category = category;
            this.defaultBinding = defaultBinding == null ? KeybindBinding.UNBOUND : defaultBinding;
            this.binding = this.defaultBinding;
        }

        public String id() {
            return id;
        }

        public String label() {
            return label;
        }

        public String category() {
            return category;
        }

        public KeybindBinding defaultBinding() {
            return defaultBinding;
        }

        public KeybindBinding binding() {
            return binding;
        }

        public boolean isDefault() {
            return binding.equals(defaultBinding);
        }

        void setBinding(KeybindBinding value) {
            this.binding = value == null ? KeybindBinding.UNBOUND : value;
        }

        void reset() {
            this.binding = this.defaultBinding;
        }
    }

    private final Map<String, Entry> entries = new LinkedHashMap<String, Entry>();

    /**
     * Registers a bindable action.
     *
     * @throws IllegalArgumentException when the id is blank or already registered
     */
    public Entry register(String id, String label, String category, KeybindBinding defaultBinding) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("Keybind id cannot be blank.");
        }
        if (entries.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate keybind id: " + id);
        }
        Entry entry = new Entry(id, label == null ? id : label,
            category == null ? "General" : category, defaultBinding);
        entries.put(id, entry);
        return entry;
    }

    public Entry get(String id) {
        Entry entry = id == null ? null : entries.get(id);
        if (entry == null) {
            throw new IllegalArgumentException("Unknown keybind: " + id);
        }
        return entry;
    }

    /** @return the entry, or null when no action of that id exists. */
    public Entry find(String id) {
        return id == null ? null : entries.get(id);
    }

    public boolean contains(String id) {
        return id != null && entries.containsKey(id);
    }

    public int size() {
        return entries.size();
    }

    public List<Entry> all() {
        return Collections.unmodifiableList(new ArrayList<Entry>(entries.values()));
    }

    /** @return every entry whose label, id, category or current binding matches the query. */
    public List<Entry> search(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ENGLISH);
        List<Entry> matched = new ArrayList<Entry>();
        for (Entry entry : entries.values()) {
            if (needle.isEmpty()
                || entry.label().toLowerCase(Locale.ENGLISH).contains(needle)
                || entry.id().toLowerCase(Locale.ENGLISH).contains(needle)
                || entry.category().toLowerCase(Locale.ENGLISH).contains(needle)
                || entry.binding().toString().toLowerCase(Locale.ENGLISH).contains(needle)) {
                matched.add(entry);
            }
        }
        return Collections.unmodifiableList(matched);
    }

    /** @return every distinct category, in first-seen order. */
    public List<String> categories() {
        List<String> categories = new ArrayList<String>();
        for (Entry entry : entries.values()) {
            if (!categories.contains(entry.category())) {
                categories.add(entry.category());
            }
        }
        return Collections.unmodifiableList(categories);
    }

    public void bind(String id, KeybindBinding binding) {
        get(id).setBinding(binding);
    }

    public void reset(String id) {
        get(id).reset();
    }

    public void resetAll() {
        for (Entry entry : entries.values()) {
            entry.reset();
        }
    }

    /**
     * Restores bindings from a persisted map of {@code id -> encoded binding}.
     * <p>
     * Unknown ids are ignored (a profile written by an older build must not resurrect a deleted
     * action) and malformed values keep the default rather than failing the whole load.
     *
     * @return the number of bindings that changed
     */
    public int applyBindings(Map<String, String> stored) {
        int applied = 0;
        if (stored == null) {
            return 0;
        }
        for (Map.Entry<String, String> entry : stored.entrySet()) {
            Entry target = entries.get(entry.getKey());
            if (target == null) {
                continue;
            }
            try {
                target.setBinding(KeybindBinding.decode(entry.getValue()));
                applied++;
            } catch (IllegalArgumentException ignored) {
                // Keep the default; the conflict reporter will show what is actually bound.
            }
        }
        return applied;
    }

    /** @return every non-default binding, keyed by action id, for the client's save path. */
    public Map<String, String> changedBindings() {
        Map<String, String> changed = new LinkedHashMap<String, String>();
        for (Entry entry : entries.values()) {
            if (!entry.isDefault()) {
                changed.put(entry.id(), entry.binding().encode());
            }
        }
        return changed;
    }
}
