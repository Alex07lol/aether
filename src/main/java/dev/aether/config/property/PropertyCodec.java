package dev.aether.config.property;

import dev.aether.keybind.KeybindBinding;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Serialises a property value to and from the single string the config document stores.
 * <p>
 * The document is a flat {@code Map<String, String>} (that is what {@code JsonConfigStore} writes),
 * so every type has to survive a string round trip. Lists are the only awkward case: they are
 * comma-joined with backslash escaping so a value containing a comma, a newline or a backslash
 * cannot split into two entries. Colours use {@code #AARRGGBB}, keybinds use their own wire form, and
 * everything else is the obvious textual value.
 * <p>
 * Decoding is strict for shapes but lenient for numbers: a value that will not parse is reported so
 * the caller can fall back to the default, instead of writing a silently wrong value back.
 */
public final class PropertyCodec {

    private PropertyCodec() {
    }

    public static String encode(PropertyType type, Object value) {
        if (value == null) {
            return "";
        }
        switch (type) {
            case BOOLEAN:
                return Boolean.TRUE.equals(value) ? "true" : "false";
            case COLOR:
                return String.format("#%08X", Integer.valueOf(((Number) value).intValue()));
            case KEYBIND:
                return ((KeybindBinding) value).encode();
            case TEXT_LIST:
                return encodeList(toStringList(value));
            case NUMBER_LIST:
                return encodeList(toStringList(value));
            case MULTI_CHOICE:
                return encodeList(toStringList(value));
            default:
                return String.valueOf(value);
        }
    }

    /**
     * @return the decoded value, never null.
     * @throws IllegalArgumentException when the text is not a value of that type
     */
    public static Object decode(PropertyType type, String text) {
        String raw = text == null ? "" : text;
        switch (type) {
            case BOOLEAN:
                return Boolean.valueOf("true".equalsIgnoreCase(raw.trim()));
            case INTEGER:
                return Integer.valueOf((int) parseNumber(raw));
            case LONG:
                return Long.valueOf((long) parseNumber(raw));
            case FLOAT:
                return Float.valueOf((float) parseNumber(raw));
            case DOUBLE:
            case RANGE:
            case NUMBER_FIELD:
                return Double.valueOf(parseNumber(raw));
            case COLOR:
                return Integer.valueOf(parseColor(raw));
            case KEYBIND:
                return KeybindBinding.decode(raw);
            case TEXT_LIST:
                return decodeList(raw);
            case MULTI_CHOICE:
                return decodeList(raw);
            case NUMBER_LIST: {
                List<String> parts = decodeList(raw);
                List<Double> numbers = new ArrayList<Double>(parts.size());
                for (String part : parts) {
                    if (part.isEmpty()) {
                        continue;
                    }
                    numbers.add(Double.valueOf(parseNumber(part)));
                }
                return numbers;
            }
            case TEXT:
            case CHOICE:
            case FILE:
            default:
                return raw;
        }
    }

    /* ── helpers ────────────────────────────────────────────────────────── */

    private static double parseNumber(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Empty number.");
        }
        try {
            return Double.parseDouble(trimmed);
        } catch (NumberFormatException malformed) {
            throw new IllegalArgumentException("Not a number: " + raw);
        }
    }

    private static int parseColor(String raw) {
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("Empty colour.");
        }
        try {
            if (trimmed.startsWith("#")) {
                String hex = trimmed.substring(1);
                long parsed = Long.parseLong(hex, 16);
                if (hex.length() <= 6) {
                    // #RRGGBB carries no alpha; fully opaque is the only sensible reading.
                    parsed |= 0xFF000000L;
                }
                return (int) parsed;
            }
            if (trimmed.startsWith("0x") || trimmed.startsWith("0X")) {
                return (int) Long.parseLong(trimmed.substring(2), 16);
            }
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException malformed) {
            throw new IllegalArgumentException("Not a colour: " + raw);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<String> toStringList(Object value) {
        List<String> result = new ArrayList<String>();
        if (value instanceof Iterable) {
            for (Object item : (Iterable<Object>) value) {
                if (item != null) {
                    result.add(String.valueOf(item));
                }
            }
        }
        return result;
    }

    /** Comma-joined with backslash escaping; an empty list encodes to the empty string. */
    public static String encodeList(List<String> values) {
        if (values == null || values.isEmpty()) {
            return "";
        }
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < values.size(); i++) {
            if (i > 0) {
                out.append(',');
            }
            escapeInto(out, values.get(i));
        }
        return out.toString();
    }

    /** @return the entries; an empty string decodes to an empty list, never a single blank entry. */
    public static List<String> decodeList(String text) {
        String raw = text == null ? "" : text;
        if (raw.isEmpty()) {
            return Collections.emptyList();
        }
        List<String> values = new ArrayList<String>();
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '\\' && i + 1 < raw.length()) {
                char escaped = raw.charAt(++i);
                if (escaped == 'n') {
                    current.append('\n');
                } else if (escaped == 't') {
                    current.append('\t');
                } else {
                    current.append(escaped);
                }
            } else if (c == ',') {
                values.add(current.toString());
                current.setLength(0);
            } else {
                current.append(c);
            }
        }
        values.add(current.toString());
        return Collections.unmodifiableList(values);
    }

    private static void escapeInto(StringBuilder out, String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' || c == ',') {
                out.append('\\').append(c);
            } else if (c == '\n') {
                out.append("\\n");
            } else if (c == '\t') {
                out.append("\\t");
            } else {
                out.append(c);
            }
        }
    }

    /** A short human reading of a value, for the settings row's right-hand summary. */
    public static String display(PropertyType type, Object value) {
        if (value == null) {
            return "";
        }
        switch (type) {
            case COLOR:
                return String.format("#%06X", Integer.valueOf(((Number) value).intValue() & 0xFFFFFF));
            case BOOLEAN:
                return Boolean.TRUE.equals(value) ? "On" : "Off";
            case KEYBIND:
                return ((KeybindBinding) value).toString();
            case MULTI_CHOICE:
            case TEXT_LIST:
            case NUMBER_LIST: {
                List<String> items = toStringList(value);
                return items.isEmpty() ? "None" : join(items);
            }
            default:
                return String.valueOf(value);
        }
    }

    private static String join(List<String> items) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) {
                out.append(", ");
            }
            out.append(items.get(i));
        }
        return out.toString();
    }
}
