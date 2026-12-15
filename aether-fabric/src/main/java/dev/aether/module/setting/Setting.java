package dev.aether.module.setting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * A single persisted module setting.
 * <p>
 * Numeric and choice settings can carry their own metadata: a {@link Range} for sliders
 * and a choice list for pills. Screens read that metadata instead of keeping id-keyed
 * tables of their own, so a new setting cannot ship with a guessed slider bound or a
 * missing option list.
 */
public final class Setting<T> {
    private final String id;
    private final String label;
    private final SettingType type;
    private final T defaultValue;
    private T value;
    private Range range;
    private List<String> choices;
    private String description;
    private final List<Runnable> changeListeners = new ArrayList<Runnable>();

    public Setting(String id, String label, SettingType type, T defaultValue) {
        if (id == null || id.trim().isEmpty()) {
            throw new IllegalArgumentException("Setting id cannot be blank.");
        }
        this.id = id;
        this.label = label;
        this.type = type;
        this.defaultValue = defaultValue;
        this.value = defaultValue;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public SettingType type() {
        return type;
    }

    public T defaultValue() {
        return defaultValue;
    }

    public T value() {
        return value;
    }

    public void setValue(T value) {
        T next = normalize(value);
        boolean changed = !Objects.equals(this.value, next);
        this.value = next;
        if (changed) {
            fireChanged();
        }
    }

    public void reset() {
        boolean changed = !Objects.equals(this.value, defaultValue);
        this.value = defaultValue;
        if (changed) {
            fireChanged();
        }
    }

    /** Adds a callback that runs after the value changes. */
    public Setting<T> onChange(Runnable listener) {
        if (listener != null) {
            changeListeners.add(listener);
        }
        return this;
    }

    private void fireChanged() {
        for (Runnable listener : new ArrayList<Runnable>(changeListeners)) {
            listener.run();
        }
    }

    /** @return the slider bounds, or {@code null} when the setting is not bounded. */
    public Range range() {
        return range;
    }

    /** @return the selectable options, or {@code null} when the setting is free-form. */
    public List<String> choices() {
        return choices;
    }

    /** @return the one-line help text shown under the setting, or {@code null}. */
    public String description() {
        return description;
    }

    /** Attaches help text for the setting's row. */
    public Setting<T> description(String text) {
        this.description = text;
        return this;
    }

    public boolean hasRange() {
        return range != null;
    }

    public boolean hasChoices() {
        return choices != null && !choices.isEmpty();
    }

    /** Attaches slider bounds. Ignores a {@code null} step and non-positive spans. */
    public Setting<T> range(int min, int max, int step) {
        this.range = new Range(min, max, step);
        this.value = normalize(this.value);
        return this;
    }

    /** Attaches the selectable options. The first entry becomes the fallback for unknown values. */
    public Setting<T> choices(String... options) {
        if (options == null || options.length == 0) {
            throw new IllegalArgumentException("A choice setting needs at least one option.");
        }
        this.choices = Collections.unmodifiableList(Arrays.asList(options.clone()));
        this.value = normalize(this.value);
        return this;
    }

    /** Keeps persisted values inside the controls shown by the settings screen. */
    @SuppressWarnings("unchecked")
    private T normalize(T candidate) {
        if (candidate == null) {
            return defaultValue;
        }
        if (choices != null && !choices.isEmpty() && !choices.contains(candidate)) {
            return (T) choices.get(0);
        }
        if (range != null && candidate instanceof Number) {
            double clamped = Math.max(range.min, Math.min(range.max,
                ((Number) candidate).doubleValue()));
            if (range.step > 0) {
                clamped = range.min + Math.round((clamped - range.min) / range.step) * range.step;
            }
            clamped = Math.max(range.min, Math.min(range.max, clamped));
            if (candidate instanceof Integer) return (T) Integer.valueOf((int) clamped);
            if (candidate instanceof Float) return (T) Float.valueOf((float) clamped);
            if (candidate instanceof Double) return (T) Double.valueOf(clamped);
        }
        return candidate;
    }

    public enum SettingType {
        BOOLEAN, NUMBER, TEXT, CHOICE, COLOR, KEYBIND
    }
}
