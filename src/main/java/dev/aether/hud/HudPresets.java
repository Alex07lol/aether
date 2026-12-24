package dev.aether.hud;

import dev.aether.config.ConfigDocument;
import dev.aether.config.ProfileStore;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * Named HUD arrangements: a saved geometry for every element, restorable as one action.
 * <p>
 * A preset is the counterpart of a layout: modules decide what a HUD element says, a profile
 * decides which modules are on, and a preset decides where everything sits and how big it is. That
 * separation is why a player can keep "streaming" and "duelling" HUDs without also swapping their
 * module configuration.
 * <p>
 * Presets live inside the one config document under {@code hudpreset.<name>.<element>.<field>}, for
 * the same reason profiles do: one file, one save path, no second store to keep in step. Only
 * geometry is stored - never module settings - so applying a preset cannot change what a HUD shows,
 * only where.
 */
public final class HudPresets {

    private static final String PREFIX = "hudpreset.";
    private static final int MAX_NAME_LENGTH = 32;

    private final Map<String, Map<String, HudHistory.Geometry>> presets =
        new TreeMap<String, Map<String, HudHistory.Geometry>>();
    private final Map<String, String> displayNames = new TreeMap<String, String>();

    /** Captures the current geometry under {@code name}, replacing a preset of the same name. */
    public boolean save(String name, HudLayout layout) {
        String display = ProfileStore.sanitize(name);
        if (display.isEmpty() || layout == null) {
            return false;
        }
        HudHistory.Snapshot snapshot = HudHistory.capture(layout);
        if (snapshot.size() == 0) {
            return false;
        }
        String key = key(display);
        presets.put(key, new LinkedHashMap<String, HudHistory.Geometry>(snapshot.elements()));
        displayNames.put(key, display);
        return true;
    }

    /**
     * Applies a saved preset through {@link HudHistory#restore}, so it uses the same clamping rules
     * the undo system uses and a preset written by an older build cannot move an element out of
     * range.
     */
    public boolean apply(String name, HudLayout layout) {
        Map<String, HudHistory.Geometry> geometry = presets.get(key(name));
        if (geometry == null || layout == null) {
            return false;
        }
        HudHistory.restore(layout, new HudHistory.Snapshot(geometry));
        return true;
    }

    public boolean delete(String name) {
        String key = key(name);
        displayNames.remove(key);
        return presets.remove(key) != null;
    }

    /** Renames in place, keeping the geometry. A target name that already exists is refused. */
    public boolean rename(String from, String to) {
        String sourceKey = key(from);
        Map<String, HudHistory.Geometry> geometry = presets.get(sourceKey);
        if (geometry == null) {
            return false;
        }
        String display = ProfileStore.sanitize(to);
        if (display.isEmpty()) {
            return false;
        }
        String targetKey = key(display);
        if (!targetKey.equals(sourceKey) && presets.containsKey(targetKey)) {
            return false;
        }
        presets.remove(sourceKey);
        displayNames.remove(sourceKey);
        presets.put(targetKey, geometry);
        displayNames.put(targetKey, display);
        return true;
    }

    public boolean duplicate(String from, String to) {
        Map<String, HudHistory.Geometry> geometry = presets.get(key(from));
        String display = ProfileStore.sanitize(to);
        if (geometry == null || display.isEmpty()) {
            return false;
        }
        String targetKey = key(display);
        if (presets.containsKey(targetKey)) {
            return false;
        }
        presets.put(targetKey, new LinkedHashMap<String, HudHistory.Geometry>(geometry));
        displayNames.put(targetKey, display);
        return true;
    }

    public boolean exists(String name) {
        return presets.containsKey(key(name));
    }

    public int size() {
        return presets.size();
    }

    /** @return the names as typed, sorted case-insensitively. */
    public List<String> names() {
        List<String> names = new ArrayList<String>(displayNames.values());
        Collections.sort(names, new java.util.Comparator<String>() {
            public int compare(String left, String right) {
                return left.compareToIgnoreCase(right);
            }
        });
        return Collections.unmodifiableList(names);
    }

    /** @return how many elements a preset would move. */
    public int elementCount(String name) {
        Map<String, HudHistory.Geometry> geometry = presets.get(key(name));
        return geometry == null ? 0 : geometry.size();
    }

    /* ── persistence ────────────────────────────────────────────────────── */

    public void writeConfig(ConfigDocument.Builder builder) {
        if (builder == null) {
            return;
        }
        for (Map.Entry<String, Map<String, HudHistory.Geometry>> preset : presets.entrySet()) {
            String name = displayNames.containsKey(preset.getKey())
                ? displayNames.get(preset.getKey()) : preset.getKey();
            for (HudHistory.Geometry element : preset.getValue().values()) {
                String prefix = PREFIX + name + "." + element.id() + ".";
                builder.put(prefix + "x", String.valueOf(element.x()));
                builder.put(prefix + "y", String.valueOf(element.y()));
                builder.put(prefix + "scale", String.valueOf(element.scale()));
                builder.put(prefix + "opacity", String.valueOf(element.opacity()));
                builder.put(prefix + "layer", String.valueOf(element.layer()));
            }
        }
    }

    /**
     * Reads every {@code hudpreset.*} value back. A partially written preset (a save interrupted
     * mid-write) still loads: an element with no x/y pair keeps the layout's current position,
     * which {@link HudHistory#restore} does by leaving it untouched.
     */
    public void applyConfig(ConfigDocument document) {
        presets.clear();
        displayNames.clear();
        if (document == null) {
            return;
        }
        Map<String, Map<String, Map<String, String>>> raw =
            new LinkedHashMap<String, Map<String, Map<String, String>>>();
        for (Map.Entry<String, String> entry : document.values().entrySet()) {
            String key = entry.getKey();
            if (!key.startsWith(PREFIX)) {
                continue;
            }
            String remainder = key.substring(PREFIX.length());
            int nameEnd = remainder.indexOf('.');
            if (nameEnd <= 0) {
                continue;
            }
            String name = remainder.substring(0, nameEnd);
            String rest = remainder.substring(nameEnd + 1);
            int elementEnd = rest.lastIndexOf('.');
            if (elementEnd <= 0) {
                continue;
            }
            String elementId = rest.substring(0, elementEnd);
            String field = rest.substring(elementEnd + 1);
            Map<String, Map<String, String>> elements = raw.get(name);
            if (elements == null) {
                elements = new LinkedHashMap<String, Map<String, String>>();
                raw.put(name, elements);
            }
            Map<String, String> fields = elements.get(elementId);
            if (fields == null) {
                fields = new LinkedHashMap<String, String>();
                elements.put(elementId, fields);
            }
            fields.put(field, entry.getValue());
        }
        for (Map.Entry<String, Map<String, Map<String, String>>> preset : raw.entrySet()) {
            String name = preset.getKey();
            Map<String, HudHistory.Geometry> geometry = new LinkedHashMap<String, HudHistory.Geometry>();
            for (Map.Entry<String, Map<String, String>> element : preset.getValue().entrySet()) {
                Map<String, String> fields = element.getValue();
                try {
                    geometry.put(element.getKey(), new HudHistory.Geometry(element.getKey(),
                        parseInt(fields.get("x"), 0),
                        parseInt(fields.get("y"), 0),
                        parseFloat(fields.get("scale"), 1.0F),
                        parseFloat(fields.get("opacity"), 1.0F),
                        parseInt(fields.get("layer"), 0)));
                } catch (RuntimeException ignored) {
                    // A corrupt field skips the element; the rest of the preset still loads.
                }
            }
            if (!geometry.isEmpty()) {
                String profileKey = key(name);
                presets.put(profileKey, geometry);
                displayNames.put(profileKey, name);
            }
        }
    }

    private static int parseInt(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }

    private static float parseFloat(String value, float fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Float.parseFloat(value.trim());
        } catch (NumberFormatException malformed) {
            return fallback;
        }
    }

    private static String key(String name) {
        String display = ProfileStore.sanitize(name);
        if (display.length() > MAX_NAME_LENGTH) {
            display = display.substring(0, MAX_NAME_LENGTH);
        }
        return display.toLowerCase(Locale.ENGLISH);
    }
}
