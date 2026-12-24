package dev.aether.config;

import dev.aether.config.property.Property;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * An ordered group of {@link Property properties} with one identity - a module's settings, or the
 * client-wide options.
 * <p>
 * The schema owns the things a screen needs and a bare setting list does not: sections (the
 * collapsible groups), visibility dependencies between properties, modification tracking against
 * defaults, and the round trip to the flat config document. It is deliberately free of any UI or
 * Minecraft types, so the settings screen, the command palette, the profile exporter and the unit
 * tests all drive the same object.
 * <p>
 * Keys in the document are {@code prefix + id}; the prefix is supplied by the caller so a schema
 * never has to know whether it is being written to the live config or into a profile snapshot.
 */
public final class ConfigSchema {

    private final String id;
    private final String name;
    private final String description;
    private final List<Property> properties;
    private final Map<String, Property> byId;

    private ConfigSchema(Builder builder) {
        this.id = builder.id;
        this.name = builder.name;
        this.description = builder.description;
        this.properties = Collections.unmodifiableList(new ArrayList<Property>(builder.properties));
        Map<String, Property> index = new LinkedHashMap<String, Property>();
        for (Property property : this.properties) {
            index.put(property.id(), property);
        }
        this.byId = Collections.unmodifiableMap(index);
    }

    public static Builder builder(String id, String name) {
        return new Builder(id, name);
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String description() {
        return description;
    }

    public List<Property> all() {
        return properties;
    }

    public int size() {
        return properties.size();
    }

    public boolean isEmpty() {
        return properties.isEmpty();
    }

    public Property find(String propertyId) {
        return propertyId == null ? null : byId.get(propertyId);
    }

    /** @throws IllegalArgumentException when the property does not exist. */
    public Property get(String propertyId) {
        Property property = find(propertyId);
        if (property == null) {
            throw new IllegalArgumentException("Unknown property '" + propertyId + "' in " + id);
        }
        return property;
    }

    public boolean contains(String propertyId) {
        return propertyId != null && byId.containsKey(propertyId);
    }

    /**
     * @return the properties that should be listed right now: a property whose declared parent does
     *     not hold one of the visible values is left out, while its stored value is untouched.
     */
    public List<Property> visible() {
        List<Property> result = new ArrayList<Property>();
        for (Property property : properties) {
            if (property.hasDependency()) {
                Property parent = find(property.dependsOnId());
                if (property.isHidden(parent)) {
                    continue;
                }
            }
            result.add(property);
        }
        return Collections.unmodifiableList(result);
    }

    /** @return every section name in first-declared order; properties with no section are absent. */
    public List<String> sections() {
        List<String> sections = new ArrayList<String>();
        for (Property property : properties) {
            String section = property.section();
            if (!section.isEmpty() && !sections.contains(section)) {
                sections.add(section);
            }
        }
        return Collections.unmodifiableList(sections);
    }

    /** @return the visible properties of one section, in declaration order. */
    public List<Property> inSection(String section) {
        List<Property> result = new ArrayList<Property>();
        String wanted = section == null ? "" : section;
        for (Property property : visible()) {
            if (property.section().equals(wanted)) {
                result.add(property);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** @return the visible properties sorted by their declared order hint (stable). */
    public List<Property> ordered() {
        List<Property> sorted = new ArrayList<Property>(visible());
        Collections.sort(sorted, new java.util.Comparator<Property>() {
            public int compare(Property left, Property right) {
                return left.order() - right.order();
            }
        });
        return Collections.unmodifiableList(sorted);
    }

    public int modifiedCount() {
        int modified = 0;
        for (Property property : properties) {
            if (!property.isDefault()) {
                modified++;
            }
        }
        return modified;
    }

    public void resetAll() {
        for (Property property : properties) {
            property.reset();
        }
    }

    /* ── persistence ────────────────────────────────────────────────────── */

    /** @return the current values keyed by {@code prefix + property id}. */
    public Map<String, String> snapshot(String prefix) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        String keyPrefix = keyPrefix(prefix);
        for (Property property : properties) {
            values.put(keyPrefix + property.id(), property.serialised());
        }
        return values;
    }

    /** Writes every value under {@code prefix + property id}. */
    public void write(ConfigDocument.Builder builder, String prefix) {
        if (builder == null) {
            return;
        }
        String keyPrefix = keyPrefix(prefix);
        for (Property property : properties) {
            builder.put(keyPrefix + property.id(), property.serialised());
        }
    }

    /**
     * Restores every value present in the document.
     * <p>
     * A missing key keeps the current value (so a profile saved by an older build does not blank a
     * newer option) and a key that will not decode is skipped rather than aborting the load.
     *
     * @return how many properties changed
     */
    public int apply(ConfigDocument document, String prefix) {
        if (document == null) {
            return 0;
        }
        String keyPrefix = keyPrefix(prefix);
        int applied = 0;
        for (Property property : properties) {
            String raw = document.get(keyPrefix + property.id(), null);
            if (raw == null) {
                continue;
            }
            try {
                property.restore(raw);
                applied++;
            } catch (RuntimeException ignored) {
                // Keep what we had; the value was written by something that does not agree with us.
            }
        }
        return applied;
    }

    /** Applies a plain key/value snapshot, as captured by {@link #snapshot(String)}. */
    public int applySnapshot(Map<String, String> values, String prefix) {
        if (values == null) {
            return 0;
        }
        String keyPrefix = keyPrefix(prefix);
        int applied = 0;
        for (Property property : properties) {
            String raw = values.get(keyPrefix + property.id());
            if (raw == null) {
                continue;
            }
            try {
                property.restore(raw);
                applied++;
            } catch (RuntimeException ignored) {
            }
        }
        return applied;
    }

    /** @return true when the query matches the schema name, its description or any property label. */
    public boolean matches(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ENGLISH);
        if (needle.isEmpty()) {
            return true;
        }
        if (name.toLowerCase(Locale.ENGLISH).contains(needle)
            || description.toLowerCase(Locale.ENGLISH).contains(needle)) {
            return true;
        }
        for (Property property : properties) {
            if (property.label().toLowerCase(Locale.ENGLISH).contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static String keyPrefix(String prefix) {
        return prefix == null || prefix.isEmpty() ? "" : prefix + ".";
    }

    @Override
    public String toString() {
        return "ConfigSchema{" + id + ", " + properties.size() + " properties}";
    }

    /** Builds a schema; property ids are unique per schema. */
    public static final class Builder {
        private final String id;
        private final String name;
        private String description = "";
        private final List<Property> properties = new ArrayList<Property>();

        private Builder(String id, String name) {
            if (id == null || id.trim().isEmpty()) {
                throw new IllegalArgumentException("Schema id cannot be blank.");
            }
            this.id = id;
            this.name = name == null || name.trim().isEmpty() ? id : name;
        }

        public Builder description(String text) {
            this.description = text == null ? "" : text;
            return this;
        }

        public Builder add(Property property) {
            if (property == null) {
                throw new IllegalArgumentException("Cannot add a null property to " + id);
            }
            for (Property existing : properties) {
                if (existing.id().equals(property.id())) {
                    throw new IllegalArgumentException("Duplicate property '" + property.id() + "' in " + id);
                }
            }
            properties.add(property);
            return this;
        }

        public Builder addAll(List<Property> additions) {
            if (additions != null) {
                for (Property property : additions) {
                    add(property);
                }
            }
            return this;
        }

        public ConfigSchema build() {
            return new ConfigSchema(this);
        }
    }
}
