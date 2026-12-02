package dev.aether.config.property;

/**
 * The kinds of value a configuration property can hold.
 * <p>
 * The set is the union of what Aether's existing {@code Setting} model already stores (boolean,
 * number, text, colour, keybind, choice) and what the OneConfig-style settings tree needs to be
 * useful without inventing values: real fractional sliders, typed lists and a file picker. Every
 * kind has exactly one editor in the UI layer, so the settings screen is driven by the type and
 * never by a per-setting table of widgets.
 */
public enum PropertyType {

    /** An on/off switch. */
    BOOLEAN("Switch"),
    /** A whole number with optional bounds, edited with a slider. */
    INTEGER("Slider"),
    /** A whole number outside slider range, edited as text. */
    LONG("Number field"),
    /** A single-precision decimal. */
    FLOAT("Number field"),
    /** A double-precision decimal outside slider range, edited as text. */
    DOUBLE("Number field"),
    /** A single-line string. */
    TEXT("Text field"),
    /** One of a fixed option list. */
    CHOICE("Dropdown"),
    /** Any number of a fixed option list. */
    MULTI_CHOICE("Multi-select"),
    /** A packed ARGB colour. */
    COLOR("Colour picker"),
    /** A keyboard key or mouse button with modifiers. */
    KEYBIND("Keybind"),
    /** A double constrained to a slider range with a step. */
    RANGE("Slider"),
    /** A double in slider range that may also be typed exactly. */
    NUMBER_FIELD("Slider + field"),
    /** A list of strings. */
    TEXT_LIST("Text list"),
    /** A list of numbers. */
    NUMBER_LIST("Number list"),
    /** A path chosen from disk. */
    FILE("File picker");

    private final String control;

    PropertyType(String control) {
        this.control = control;
    }

    /** The editor label the settings screen can show in a tooltip. */
    public String control() {
        return this.control;
    }

    public boolean isNumeric() {
        return this == INTEGER || this == LONG || this == FLOAT || this == DOUBLE
            || this == RANGE || this == NUMBER_FIELD;
    }

    /** True for the kinds that are a whole number in storage. */
    public boolean isIntegral() {
        return this == INTEGER || this == LONG;
    }

    /** True for the kinds edited on a track rather than as free text. */
    public boolean isSlider() {
        return this == INTEGER || this == RANGE || this == NUMBER_FIELD;
    }

    public boolean isList() {
        return this == TEXT_LIST || this == NUMBER_LIST || this == MULTI_CHOICE;
    }

    public boolean isSwitch() {
        return this == BOOLEAN;
    }
}
