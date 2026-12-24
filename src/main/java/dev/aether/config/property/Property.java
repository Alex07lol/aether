package dev.aether.config.property;

import dev.aether.keybind.KeybindBinding;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * One typed configuration entry: its stable id, the metadata a settings screen shows, and its value.
 * <p>
 * This is the single property model the whole client exposes. Module settings are wrapped into it by
 * {@code ModuleConfigIndex} rather than duplicated, so there is exactly one description of every
 * option: the module's own {@code Setting}. A property adds what a setting could not carry - a
 * section, an ordering hint, a description, a visibility dependency and a validator - which is what
 * lets one generic editor render every screen.
 * <p>
 * Identity ({@link #id()}, label, type, default) is immutable; only the value and the UI metadata
 * change. Values are always stored in a canonical form ({@code Boolean}, {@code Integer},
 * {@code Long}, {@code Float}, {@code Double}, {@code String}, {@code List<String>},
 * {@code List<Double>}, {@code KeybindBinding}) so the codec and the editors can switch on
 * {@link #type()} without asking the owning module anything.
 */
public final class Property {

    private final String id;
    private final String label;
    private final PropertyType type;
    /**
     * The declared default. Not final because attaching bounds snaps it onto the same grid as the
     * value: otherwise a default that sits between two steps would make "reset" land off-grid and
     * the property would immediately look modified again.
     */
    private Object defaultValue;
    private final List<String> options;

    private Object value;
    private String description = "";
    private String section = "";
    private int order;
    private double min;
    private double max;
    private double step = 1.0D;
    private boolean bounded;
    private String dependsOnId;
    private List<String> dependsOnValues = Collections.emptyList();

    private Property(String id, String label, PropertyType type, Object defaultValue, List<String> options) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("Property id cannot be blank.");
        }
        this.id = id;
        this.label = label == null || label.trim().isEmpty() ? id : label;
        this.type = type;
        this.defaultValue = defaultValue;
        this.options = options == null ? Collections.<String>emptyList() : options;
        this.value = defaultValue;
    }

    /* ── factories ──────────────────────────────────────────────────────── */

    public static Property bool(String id, String label, boolean defaultValue) {
        return new Property(id, label, PropertyType.BOOLEAN, Boolean.valueOf(defaultValue), null);
    }

    public static Property integer(String id, String label, int defaultValue, int min, int max, int step) {
        Property property = new Property(id, label, PropertyType.INTEGER, Integer.valueOf(defaultValue), null);
        return property.bounds(min, max, step);
    }

    public static Property integer(String id, String label, int defaultValue) {
        return new Property(id, label, PropertyType.INTEGER, Integer.valueOf(defaultValue), null);
    }

    public static Property longNumber(String id, String label, long defaultValue) {
        return new Property(id, label, PropertyType.LONG, Long.valueOf(defaultValue), null);
    }

    public static Property decimal(String id, String label, double defaultValue) {
        return new Property(id, label, PropertyType.DOUBLE, Double.valueOf(defaultValue), null);
    }

    public static Property range(String id, String label, double defaultValue, double min, double max, double step) {
        Property property = new Property(id, label, PropertyType.RANGE, Double.valueOf(defaultValue), null);
        return property.bounds(min, max, step);
    }

    public static Property numberField(String id, String label, double defaultValue,
                                       double min, double max, double step) {
        Property property = new Property(id, label, PropertyType.NUMBER_FIELD, Double.valueOf(defaultValue), null);
        return property.bounds(min, max, step);
    }

    public static Property text(String id, String label, String defaultValue) {
        return new Property(id, label, PropertyType.TEXT, defaultValue == null ? "" : defaultValue, null);
    }

    public static Property choice(String id, String label, String defaultValue, String... options) {
        if (options == null || options.length == 0) {
            throw new IllegalArgumentException("A choice property needs at least one option: " + id);
        }
        List<String> frozen = Collections.unmodifiableList(Arrays.asList(options.clone()));
        String initial = defaultValue;
        if (initial == null || !frozen.contains(initial)) {
            initial = frozen.get(0);
        }
        return new Property(id, label, PropertyType.CHOICE, initial, frozen);
    }

    public static Property multiChoice(String id, String label, List<String> defaults, String... options) {
        if (options == null || options.length == 0) {
            throw new IllegalArgumentException("A multi-select property needs at least one option: " + id);
        }
        List<String> frozen = Collections.unmodifiableList(Arrays.asList(options.clone()));
        List<String> selected = new ArrayList<String>();
        if (defaults != null) {
            for (String candidate : defaults) {
                if (frozen.contains(candidate)) {
                    selected.add(candidate);
                }
            }
        }
        return new Property(id, label, PropertyType.MULTI_CHOICE,
            Collections.unmodifiableList(selected), frozen);
    }

    public static Property color(String id, String label, int argb) {
        return new Property(id, label, PropertyType.COLOR, Integer.valueOf(argb), null);
    }

    public static Property keybind(String id, String label, int defaultKeyCode) {
        return new Property(id, label, PropertyType.KEYBIND,
            KeybindBinding.fromLegacy(defaultKeyCode), null);
    }

    public static Property keybind(String id, String label, KeybindBinding defaultValue) {
        return new Property(id, label, PropertyType.KEYBIND,
            defaultValue == null ? KeybindBinding.UNBOUND : defaultValue, null);
    }

    public static Property textList(String id, String label, List<String> defaults) {
        return new Property(id, label, PropertyType.TEXT_LIST, freeze(defaults), null);
    }

    public static Property numberList(String id, String label, List<Double> defaults) {
        return new Property(id, label, PropertyType.NUMBER_LIST, freeze(defaults), null);
    }

    public static Property file(String id, String label, String defaultPath) {
        return new Property(id, label, PropertyType.FILE, defaultPath == null ? "" : defaultPath, null);
    }

    /* ── metadata (fluent) ──────────────────────────────────────────────── */

    public Property description(String text) {
        this.description = text == null ? "" : text;
        return this;
    }

    /** The collapsible group this property is listed under; blank means the default group. */
    public Property section(String name) {
        this.section = name == null ? "" : name.trim();
        return this;
    }

    public Property order(int index) {
        this.order = index;
        return this;
    }

    /** Bounds for a numeric property; ignored for every other type. */
    public Property bounds(double min, double max, double step) {
        if (max <= min) {
            throw new IllegalArgumentException("Property bounds need max > min: " + id);
        }
        this.min = min;
        this.max = max;
        this.step = step <= 0.0D ? 1.0D : step;
        this.bounded = true;
        this.defaultValue = normalise(this.defaultValue);
        this.value = normalise(this.value);
        return this;
    }

    /**
     * Shows this property only while {@code parentId} holds one of {@code values}.
     * <p>
     * This is how a module's colour control is hidden until its "custom colour" switch is on, or an
     * advanced control is hidden until its enum is set to Advanced. The dependency is evaluated by
     * {@code ConfigSchema}, so hiding is a read-time decision and never destroys the stored value.
     */
    public Property dependsOn(String parentId, String... values) {
        this.dependsOnId = parentId == null || parentId.trim().isEmpty() ? null : parentId;
        this.dependsOnValues = values == null ? Collections.<String>emptyList()
            : Collections.unmodifiableList(new ArrayList<String>(Arrays.asList(values.clone())));
        return this;
    }

    /* ── reads ──────────────────────────────────────────────────────────── */

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public PropertyType type() {
        return type;
    }

    public String description() {
        return description;
    }

    public String section() {
        return section;
    }

    public int order() {
        return order;
    }

    public List<String> options() {
        return options;
    }

    public Object value() {
        return value;
    }

    public Object defaultValue() {
        return defaultValue;
    }

    public double min() {
        return min;
    }

    public double max() {
        return max;
    }

    public double step() {
        return step;
    }

    public boolean isBounded() {
        return bounded;
    }

    public String dependsOnId() {
        return dependsOnId;
    }

    public List<String> dependsOnValues() {
        return dependsOnValues;
    }

    public boolean hasDependency() {
        return dependsOnId != null;
    }

    public boolean isDefault() {
        return equal(value, defaultValue);
    }

    /**
     * True for a property with a dependency whose parent currently hides it.
     * <p>
     * A dependency whose parent does not exist leaves the property visible: a settings row that
     * silently disappears because of a typo in its metadata is much harder to notice than one that
     * shows up when it was meant to be gated.
     */
    public boolean isHidden(Property parent) {
        if (!hasDependency() || parent == null) {
            return false;
        }
        String current = PropertyCodec.encode(parent.type(), parent.value());
        for (String allowed : dependsOnValues) {
            if (allowed.equalsIgnoreCase(current)) {
                return false;
            }
        }
        return true;
    }

    public boolean asBoolean() {
        return Boolean.TRUE.equals(value);
    }

    public int asInt() {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    public long asLong() {
        return value instanceof Number ? ((Number) value).longValue() : 0L;
    }

    public double asDouble() {
        return value instanceof Number ? ((Number) value).doubleValue() : 0.0D;
    }

    public String asString() {
        return value == null ? "" : String.valueOf(value);
    }

    public int asColor() {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    public KeybindBinding asKeybind() {
        return value instanceof KeybindBinding ? (KeybindBinding) value : KeybindBinding.UNBOUND;
    }

    @SuppressWarnings("unchecked")
    public List<String> asStrings() {
        return value instanceof List ? (List<String>) value : Collections.<String>emptyList();
    }

    @SuppressWarnings("unchecked")
    public List<Double> asNumbers() {
        return value instanceof List ? (List<Double>) value : Collections.<Double>emptyList();
    }

    /* ── writes ─────────────────────────────────────────────────────────── */

    /**
     * Sets the value after normalising it into the property's canonical form.
     *
     * @throws IllegalArgumentException when the value cannot be that type (a UI bug worth hearing
     *     about), as opposed to clamping, which is silent
     */
    public void set(Object candidate) {
        this.value = normalise(coerce(candidate));
    }

    /** Restores a serialised value; malformed input is refused so the caller keeps the current one. */
    public void restore(String serialised) {
        this.value = normalise(PropertyCodec.decode(type, serialised));
    }

    public void reset() {
        this.value = defaultValue;
    }

    /**
     * @return null when the candidate is acceptable, otherwise the message a settings row shows.
     *     <p>
     *     Out-of-range numbers are <em>not</em> refused: they are clamped by {@link #set}, which is
     *     the same contract the module {@code Setting} model has always had, so an older config or
     *     profile can never be rejected for holding a value this build narrowed. What is refused is
     *     a value that cannot be represented at all - text where a number belongs, or an option that
     *     is not on the list - because clamping those would silently pick a different setting.
     */
    public String validate(Object candidate) {
        if (candidate == null) {
            return label + " needs a value.";
        }
        try {
            if (type == PropertyType.CHOICE) {
                String text = String.valueOf(candidate);
                return options.contains(text) ? null
                    : "'" + text + "' is not an option for " + label + ".";
            }
            if (type == PropertyType.MULTI_CHOICE) {
                for (String item : asStringList(candidate)) {
                    if (!options.contains(item)) {
                        return "'" + item + "' is not an option for " + label + ".";
                    }
                }
                return null;
            }
            coerce(candidate);
            return null;
        } catch (IllegalArgumentException invalid) {
            return invalid.getMessage();
        }
    }

    /** The serialised form the config document stores. */
    public String serialised() {
        return PropertyCodec.encode(type, value);
    }

    /** The short right-hand summary a settings row shows. */
    public String display() {
        return PropertyCodec.display(type, value);
    }

    @Override
    public String toString() {
        return id + "=" + serialised();
    }

    /* ── internals ──────────────────────────────────────────────────────── */

    private Object coerce(Object candidate) {
        switch (type) {
            case BOOLEAN:
                if (candidate instanceof Boolean) {
                    return candidate;
                }
                return Boolean.valueOf(String.valueOf(candidate));
            case INTEGER:
                if (candidate instanceof Number) {
                    return Integer.valueOf(((Number) candidate).intValue());
                }
                return Integer.valueOf((int) parseNumber(candidate));
            case LONG:
                if (candidate instanceof Number) {
                    return Long.valueOf(((Number) candidate).longValue());
                }
                return Long.valueOf((long) parseNumber(candidate));
            case FLOAT:
                if (candidate instanceof Number) {
                    return Float.valueOf(((Number) candidate).floatValue());
                }
                return Float.valueOf((float) parseNumber(candidate));
            case DOUBLE:
            case RANGE:
            case NUMBER_FIELD:
                if (candidate instanceof Number) {
                    return Double.valueOf(((Number) candidate).doubleValue());
                }
                return Double.valueOf(parseNumber(candidate));
            case COLOR:
                if (candidate instanceof Number) {
                    return Integer.valueOf(((Number) candidate).intValue());
                }
                return PropertyCodec.decode(PropertyType.COLOR, String.valueOf(candidate));
            case KEYBIND:
                if (candidate instanceof KeybindBinding) {
                    return candidate;
                }
                if (candidate instanceof Number) {
                    return KeybindBinding.fromLegacy(((Number) candidate).intValue());
                }
                return KeybindBinding.decode(String.valueOf(candidate));
            case TEXT_LIST:
                return freeze(asStringList(candidate));
            case NUMBER_LIST: {
                List<Double> numbers = new ArrayList<Double>();
                for (String item : asStringList(candidate)) {
                    if (!item.isEmpty()) {
                        numbers.add(Double.valueOf(parseNumber(item)));
                    }
                }
                return Collections.unmodifiableList(numbers);
            }
            case MULTI_CHOICE: {
                List<String> selected = new ArrayList<String>();
                for (String item : asStringList(candidate)) {
                    if (options.contains(item) && !selected.contains(item)) {
                        selected.add(item);
                    }
                }
                return Collections.unmodifiableList(selected);
            }
            case CHOICE: {
                String text = String.valueOf(candidate);
                return options.contains(text) ? text : options.isEmpty() ? text : options.get(0);
            }
            case TEXT:
            case FILE:
            default:
                return candidate == null ? "" : String.valueOf(candidate);
        }
    }

    private Object normalise(Object candidate) {
        if (!bounded || !(candidate instanceof Number)) {
            return candidate;
        }
        // Snapping is anchored at the minimum, not at zero: a slider declared 1..11 step 2 has the
        // stops 1, 3, 5, ... and a value of 4 belongs on 5, not on 6.
        double offset = ((Number) candidate).doubleValue() - min;
        double snapped = min + Math.round(offset / step) * step;
        if (type.isIntegral()) {
            long clamped = Math.max((long) Math.ceil(min), Math.min((long) Math.floor(max), Math.round(snapped)));
            return type == PropertyType.INTEGER ? Integer.valueOf((int) clamped) : Long.valueOf(clamped);
        }
        double bounded = Math.max(min, Math.min(max, snapped));
        // Rounding can leave a floating-point tail (0.1 * 3 = 0.30000000000000004); round to the
        // step's own precision so a saved value reads the same as the slider.
        double scale = 1.0D / step;
        return Double.valueOf(Math.round(bounded * scale) / scale);
    }

    private static double parseNumber(Object candidate) {
        try {
            return Double.parseDouble(String.valueOf(candidate).trim());
        } catch (NumberFormatException malformed) {
            throw new IllegalArgumentException("Not a number: " + candidate);
        }
    }

    private static List<String> asStringList(Object candidate) {
        List<String> result = new ArrayList<String>();
        if (candidate == null) {
            return result;
        }
        if (candidate instanceof Iterable) {
            for (Object item : (Iterable<?>) candidate) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
            return result;
        }
        if (candidate instanceof String) {
            String text = (String) candidate;
            if (text.isEmpty()) {
                return result;
            }
            for (String part : text.split(",", -1)) {
                result.add(part.trim());
            }
            return result;
        }
        result.add(String.valueOf(candidate));
        return result;
    }

    private static List<String> freeze(List<?> values) {
        List<String> frozen = new ArrayList<String>();
        if (values != null) {
            for (Object item : values) {
                if (item != null) {
                    frozen.add(String.valueOf(item));
                }
            }
        }
        return Collections.unmodifiableList(frozen);
    }

    private static boolean equal(Object left, Object right) {
        return left == null ? right == null : left.equals(right);
    }

}
