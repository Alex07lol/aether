package dev.aether.config;

import dev.aether.config.property.Property;
import dev.aether.config.property.PropertyCodec;
import dev.aether.config.property.PropertyType;
import dev.aether.keybind.KeybindBinding;
import dev.aether.module.ClientModule;
import dev.aether.module.ClientModule.ModuleState;
import dev.aether.module.ModuleRegistry;
import dev.aether.module.setting.Setting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * One typed settings model for everything the client can configure.
 * <p>
 * Every registered module already owns its options as {@link Setting} objects; this class wraps
 * them in {@link Property} objects instead of declaring a parallel tree. The wrap carries a live
 * mirror: {@link #pull()} copies each setting into its property, and every write through
 * {@link #set} goes back through {@code Setting.restoreValue}, so range clamping, choice
 * validation and the existing save path keep working exactly as before. Nothing in the client has
 * two definitions of a setting to keep in sync.
 * <p>
 * The index is also the search surface: modules, their options and the client-level schema are
 * ranked together for the command palette. It is Minecraft-free, so the whole model is unit tested
 * without a game running.
 */
public final class ModuleConfigIndex {

    /** The property every module schema carries for its on/off switch. */
    private static final String ENABLED_ID = "enabled";

    /** One ranked search result. */
    public static final class Hit {
        private final String schemaId;
        private final String propertyId;
        private final String label;
        private final String subtitle;
        private final int score;

        Hit(String schemaId, String propertyId, String label, String subtitle, int score) {
            this.schemaId = schemaId;
            this.propertyId = propertyId;
            this.label = label;
            this.subtitle = subtitle;
            this.score = score;
        }

        /** The module id, or {@code aether} for the client-wide schema. */
        public String schemaId() {
            return schemaId;
        }

        /** The property id, or null for a module-level result. */
        public String propertyId() {
            return propertyId;
        }

        public String label() {
            return label;
        }

        public String subtitle() {
            return subtitle;
        }

        public int score() {
            return score;
        }

        @Override
        public String toString() {
            return label + " (" + subtitle + ")";
        }
    }

    /** A property mirror bound to the setting that owns the real value. */
    private static final class Mirror {
        private final ClientModule module;
        private final Setting<?> setting;
        private final Property property;

        Mirror(ClientModule module, Setting<?> setting, Property property) {
            this.module = module;
            this.setting = setting;
            this.property = property;
        }

        void pull() {
            try {
                property.restore(setting.serializeValue());
            } catch (RuntimeException ignored) {
                // A setting holding something the property type cannot express keeps its default;
                // the setting itself is still the source of truth for the module.
            }
        }

        void push() {
            setting.restoreValue(wireValue(property));
        }
    }

    private final ModuleRegistry registry;
    private final Map<String, ConfigSchema> schemas = new LinkedHashMap<String, ConfigSchema>();
    private final Map<String, Map<String, Mirror>> mirrors = new LinkedHashMap<String, Map<String, Mirror>>();
    private final List<ConfigSchema> external = new ArrayList<ConfigSchema>();

    /** Builds a schema for every registered module, plus synthetic {@code enabled} toggles. */
    public ModuleConfigIndex(ModuleRegistry modules) {
        this.registry = modules;
        if (modules != null) {
            for (ClientModule module : modules.all()) {
                register(module);
            }
        }
        pull();
    }

    /* ── building ───────────────────────────────────────────────────────── */

    private void register(ClientModule module) {
        String moduleId = module.metadata().id();
        ConfigSchema.Builder builder = ConfigSchema.builder(moduleId, module.metadata().name())
            .description(module.metadata().description());

        Map<String, Mirror> moduleMirrors = new LinkedHashMap<String, Mirror>();

        boolean settingNamedEnabled = false;
        for (Setting<?> setting : module.settings()) {
            if (ENABLED_ID.equals(setting.id())) {
                settingNamedEnabled = true;
                break;
            }
        }
        if (!settingNamedEnabled) {
            Property enabled = Property.bool(ENABLED_ID, "Enabled", isEnabled(module))
                .description("Switch this module on or off.")
                .section("State")
                .order(-100);
            builder.add(enabled);
        }

        int order = 0;
        for (Setting<?> setting : module.settings()) {
            Property property = propertyFor(module, setting, order++);
            if (property == null) {
                continue;
            }
            builder.add(property);
            moduleMirrors.put(setting.id(), new Mirror(module, setting, property));
        }

        ConfigSchema schema = builder.build();
        schemas.put(moduleId, schema);
        mirrors.put(moduleId, moduleMirrors);
    }

    /** @return how many options a module exposes besides its enable switch. */
    public int optionCount(String moduleId) {
        ConfigSchema schema = schemas.get(moduleId);
        if (schema == null) {
            return 0;
        }
        int count = 0;
        for (Property property : schema.all()) {
            if (!ENABLED_ID.equals(property.id())) {
                count++;
            }
        }
        return count;
    }

    /**
     * Translates one setting into a property. Unsupported setting types are skipped rather than
     * guessed at: a module that grows a new setting type must extend this mapping, which is the
     * only place that knows the correspondence.
     */
    private static Property propertyFor(ClientModule module, Setting<?> setting, int order) {
        PropertyType type;
        Property property;
        switch (setting.type()) {
            case BOOLEAN:
                property = Property.bool(setting.id(), setting.label(), Boolean.TRUE.equals(setting.value()));
                break;
            case NUMBER:
                if (setting.hasRange()) {
                    Setting.Range range = setting.range();
                    property = Property.integer(setting.id(), setting.label(),
                        intValue(setting.value()), range.min(), range.max(), range.step());
                } else {
                    property = Property.integer(setting.id(), setting.label(), intValue(setting.value()));
                }
                break;
            case TEXT:
                property = Property.text(setting.id(), setting.label(), String.valueOf(setting.value()));
                break;
            case CHOICE:
                if (setting.choices() == null || setting.choices().isEmpty()) {
                    return null;
                }
                property = Property.choice(setting.id(), setting.label(), String.valueOf(setting.value()),
                    setting.choices().toArray(new String[0]));
                break;
            case COLOR:
                property = Property.color(setting.id(), setting.label(), intValue(setting.value()));
                break;
            case KEYBIND:
                property = Property.keybind(setting.id(), setting.label(), intValue(setting.value()));
                break;
            default:
                return null;
        }
        property.section("Settings").order(order);
        return property;
    }

    /**
     * Adds a schema the client owns outside the module registry (the client-wide options and the
     * renderer selection), so it is searchable and resettable through the same model.
     */
    public void registerSchema(ConfigSchema schema) {
        if (schema == null) {
            return;
        }
        external.add(schema);
    }

    /* ── reads ──────────────────────────────────────────────────────────── */

    public ConfigSchema schema(String moduleId) {
        ConfigSchema schema = moduleId == null ? null : schemas.get(moduleId);
        if (schema == null) {
            throw new IllegalArgumentException("No configuration for: " + moduleId);
        }
        return schema;
    }

    public ConfigSchema findSchema(String id) {
        ConfigSchema schema = id == null ? null : schemas.get(id);
        if (schema != null) {
            return schema;
        }
        for (ConfigSchema candidate : external) {
            if (candidate.id().equals(id)) {
                return candidate;
            }
        }
        return null;
    }

    /** @return every schema, module schemas in registration order then client-level schemas. */
    public List<ConfigSchema> schemas() {
        List<ConfigSchema> all = new ArrayList<ConfigSchema>(schemas.values());
        all.addAll(external);
        return Collections.unmodifiableList(all);
    }

    public int moduleCount() {
        return schemas.size();
    }

    public int propertyCount() {
        int total = 0;
        for (ConfigSchema schema : schemas()) {
            total += schema.size();
        }
        return total;
    }

    /** @return the property at {@code moduleId}/{@code propertyId}, or null. */
    public Property property(String moduleId, String propertyId) {
        ConfigSchema schema = findSchema(moduleId);
        return schema == null ? null : schema.find(propertyId);
    }

    /* ── writes ─────────────────────────────────────────────────────────── */

    /**
     * Copies every setting into its property mirror. Call after anything outside the index changed
     * a setting (a module toggled from the list, a profile applied, a config loaded).
     */
    public void pull() {
        for (Map.Entry<String, Map<String, Mirror>> entry : mirrors.entrySet()) {
            for (Mirror mirror : entry.getValue().values()) {
                mirror.pull();
            }
            ConfigSchema schema = schemas.get(entry.getKey());
            Property enabled = schema == null ? null : schema.find("enabled");
            if (enabled != null) {
                enabled.set(Boolean.valueOf(enabledState(entry.getKey())));
            }
        }
    }

    /** Copies one module's settings into their mirrors, without touching any other module. */
    public void pull(String moduleId) {
        Map<String, Mirror> moduleMirrors = mirrors.get(moduleId);
        if (moduleMirrors != null) {
            for (Mirror mirror : moduleMirrors.values()) {
                mirror.pull();
            }
        }
        ConfigSchema schema = schemas.get(moduleId);
        if (schema != null) {
            Property enabled = schema.find("enabled");
            if (enabled != null) {
                enabled.set(Boolean.valueOf(enabledState(moduleId)));
            }
        }
    }

    /**
     * Writes a property value back to whatever owns it.
     *
     * @return true when the value changed
     * @throws IllegalArgumentException when the value fails validation
     */
    public boolean set(String moduleId, String propertyId, Object value) {
        ConfigSchema schema = schema(moduleId);
        Property property = schema.get(propertyId);
        String problem = property.validate(value);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        if ("enabled".equals(propertyId)) {
            boolean enable = Boolean.parseBoolean(String.valueOf(value));
            if (enable == enabledState(moduleId)) {
                return false;
            }
            registry.setEnabled(moduleId, enable);
            property.set(Boolean.valueOf(enable));
            return true;
        }
        Map<String, Mirror> moduleMirrors = mirrors.get(moduleId);
        Mirror mirror = moduleMirrors == null ? null : moduleMirrors.get(propertyId);
        property.set(value);
        if (mirror != null) {
            mirror.push();
            mirror.pull();
        }
        return true;
    }

    /** Resets one property to the value its owner declares as default. */
    public void reset(String moduleId, String propertyId) {
        ConfigSchema schema = schema(moduleId);
        Property property = schema.get(propertyId);
        if ("enabled".equals(propertyId)) {
            property.reset();
            return;
        }
        Map<String, Mirror> moduleMirrors = mirrors.get(moduleId);
        Mirror mirror = moduleMirrors == null ? null : moduleMirrors.get(propertyId);
        if (mirror == null) {
            property.reset();
            return;
        }
        mirror.setting.reset();
        mirror.pull();
    }

    /** Resets every property of one module (the settings scene's reset button). */
    public int resetModule(String moduleId) {
        ConfigSchema schema = schema(moduleId);
        int reset = 0;
        for (Property property : schema.all()) {
            if (!property.isDefault()) {
                reset++;
            }
        }
        Map<String, Mirror> moduleMirrors = mirrors.get(moduleId);
        if (moduleMirrors != null) {
            for (Mirror mirror : moduleMirrors.values()) {
                mirror.setting.reset();
                mirror.pull();
            }
        }
        return reset;
    }

    /* ── copy / paste ───────────────────────────────────────────────────── */

    /** @return one module's current values, keyed by property id (a settings clipboard). */
    public Map<String, String> copyModule(String moduleId) {
        Map<String, String> values = new LinkedHashMap<String, String>();
        for (Property property : schema(moduleId).all()) {
            values.put(property.id(), property.serialised());
        }
        return values;
    }

    /**
     * Applies a copied settings map, skipping anything unknown or invalid so a paste written by a
     * different build cannot corrupt this one.
     *
     * @return how many properties were applied
     */
    public int pasteModule(String moduleId, Map<String, String> values) {
        if (values == null) {
            return 0;
        }
        ConfigSchema schema = schema(moduleId);
        int applied = 0;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if ("enabled".equals(entry.getKey())) {
                continue;
            }
            Property property = schema.find(entry.getKey());
            if (property == null) {
                continue;
            }
            try {
                set(moduleId, property.id(), PropertyCodec.decode(property.type(), entry.getValue()));
                applied++;
            } catch (RuntimeException ignored) {
                // Value from another build does not fit this one; leave this option alone.
            }
        }
        return applied;
    }

    /* ── search ─────────────────────────────────────────────────────────── */

    /**
     * Ranks modules and their options against a query.
     * <p>
     * Module names outrank option labels, which outrank descriptions and ids, so typing "fps"
     * offers the module before the ten settings that mention frames.
     */
    public List<Hit> search(String query) {
        String needle = query == null ? "" : query.trim().toLowerCase(Locale.ENGLISH);
        List<Hit> hits = new ArrayList<Hit>();
        if (needle.isEmpty()) {
            return Collections.unmodifiableList(hits);
        }
        for (ConfigSchema schema : schemas()) {
            String name = schema.name().toLowerCase(Locale.ENGLISH);
            String description = schema.description().toLowerCase(Locale.ENGLISH);
            int moduleScore = best(score(name, needle), score(schema.id().toLowerCase(Locale.ENGLISH), needle) - 6,
                score(description, needle) - 8);
            if (moduleScore >= 0) {
                hits.add(new Hit(schema.id(), null, schema.name(), "Module", moduleScore + 20));
            }
            for (Property property : schema.all()) {
                String label = property.label().toLowerCase(Locale.ENGLISH);
                String propertyDescription = property.description().toLowerCase(Locale.ENGLISH);
                int propertyScore = best(score(label, needle), score(property.id().toLowerCase(Locale.ENGLISH), needle) - 4,
                    score(propertyDescription, needle) - 8);
                if (propertyScore >= 0) {
                    hits.add(new Hit(schema.id(), property.id(), property.label(),
                        schema.name() + " · " + (property.section().isEmpty() ? "Settings" : property.section()),
                        propertyScore + (name.contains(needle) ? 10 : 0)));
                }
            }
        }
        for (ConfigSchema candidate : external) {
            if (candidate.matches(needle)) {
                hits.add(new Hit(candidate.id(), null, candidate.name(), "Client", 12));
            }
            for (Property property : candidate.all()) {
                int propertyScore = best(score(property.label().toLowerCase(Locale.ENGLISH), needle),
                    score(property.id().toLowerCase(Locale.ENGLISH), needle) - 4,
                    score(property.description().toLowerCase(Locale.ENGLISH), needle) - 8);
                if (propertyScore >= 0) {
                    hits.add(new Hit(candidate.id(), property.id(), property.label(),
                        candidate.name(), propertyScore));
                }
            }
        }
        Collections.sort(hits, new java.util.Comparator<Hit>() {
            public int compare(Hit left, Hit right) {
                return right.score() - left.score();
            }
        });
        return Collections.unmodifiableList(hits);
    }

    /* ── internals ──────────────────────────────────────────────────────── */

    private boolean enabledState(String moduleId) {
        if (registry == null) {
            return false;
        }
        ClientModule module;
        try {
            module = registry.get(moduleId);
        } catch (IllegalArgumentException unknown) {
            return false;
        }
        return isEnabled(module);
    }

    private static boolean isEnabled(ClientModule module) {
        return module.state() == ModuleState.ENABLED;
    }

    private static int intValue(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    /** The string a {@code Setting} understands for a property's canonical value. */
    private static String wireValue(Property property) {
        switch (property.type()) {
            case KEYBIND: {
                KeybindBinding binding = property.asKeybind();
                return String.valueOf(binding.legacyCode());
            }
            case COLOR:
                return String.valueOf(property.asColor());
            case BOOLEAN:
                return Boolean.toString(property.asBoolean());
            case INTEGER:
            case LONG:
                return String.valueOf(property.asLong());
            case FLOAT:
            case DOUBLE:
            case RANGE:
            case NUMBER_FIELD:
                return String.valueOf(property.asDouble());
            default:
                return property.serialised();
        }
    }

    private static int best(int... scores) {
        int best = -1;
        for (int score : scores) {
            if (score > best) {
                best = score;
            }
        }
        return best;
    }

    /** Subsequence match with a contiguity bonus; -1 when the needle does not fit. */
    static int score(String haystack, String needle) {
        if (needle.isEmpty()) {
            return 0;
        }
        int cursor = 0;
        int total = 0;
        int streak = 0;
        for (int i = 0; i < needle.length(); i++) {
            char want = needle.charAt(i);
            int found = haystack.indexOf(want, cursor);
            if (found < 0) {
                return -1;
            }
            if (found == cursor) {
                streak++;
                total += 4 + streak;
            } else {
                streak = 0;
                total += 2 - Math.min(2, found - cursor);
            }
            cursor = found + 1;
        }
        if (haystack.contains(needle)) {
            total += 24;
        }
        return total;
    }
}
