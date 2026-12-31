package dev.aether.fabric.ui;

import dev.aether.module.setting.Range;
import dev.aether.module.setting.Setting;
import java.util.*;

/** Local edits. Never mutate the registry or fire module listeners while previewing. */
final class SetupDraft {
    private final List<Setting<?>> controls = new ArrayList<>();
    private final Map<String,Object> values = new HashMap<>();
    private final Map<String,Object> original = new HashMap<>();
    private final Map<String,String> hexColors = new HashMap<>();
    boolean enabled;

    SetupDraft(List<Setting<?>> settings, boolean enabled) {
        this.enabled = enabled;
        for (Setting<?> s : settings) {
            String id = s.id();
            // Position belongs to the HUD editor and shortcuts to the keybind screen.
            if (id.equals("xFine") || id.equals("yFine") || id.equals("xPercent") || id.equals("yPercent")) continue;
            switch (s.type()) {
                case BOOLEAN: case COLOR: break;
                case NUMBER: if (!s.hasRange()) continue; break;
                case CHOICE: if (!s.hasChoices()) continue; break;
                default: continue;
            }
            controls.add(s);
            original.put(id, s.value());
        }
        reset();
    }

    void reset() {
        values.putAll(original);
        hexColors.clear();
    }

    String hex(String id) {
        String label = hexColors.get(id);
        if (label == null) {
            label = String.format(Locale.ROOT, "#%08X", number(id));
            hexColors.put(id, label);
        }
        return label;
    }
    int size() { return controls.size(); }
    Setting<?> control(int i) { return controls.get(i); }
    boolean flag(String id) { return Boolean.TRUE.equals(values.get(id)); }
    int number(String id) { return (Integer) values.get(id); }
    String text(String id) { return String.valueOf(values.get(id)); }

    void adjust(int index, int direction) {
        Setting<?> s = control(index);
        String id = s.id();
        switch (s.type()) {
            case BOOLEAN:
                values.put(id, !flag(id));
                if (id.equals("background")) values.put("inheritStyle", false);
                break;
            case NUMBER:
                Range r = s.range();
                int next = number(id) + direction * Math.max(1, r.step);
                values.put(id, Math.max(r.min, Math.min(r.max, next)));
                break;
            case CHOICE:
                List<String> options = s.choices();
                values.put(id, options.get(Math.floorMod(options.indexOf(text(id)) + direction, options.size())));
                break;
            default: break;
        }
    }

    void color(int index, int argb) {
        String id = control(index).id();
        values.put(id, argb);
        hexColors.remove(id);
        if (values.containsKey("inheritStyle")) values.put("inheritStyle", false);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    void commit() {
        for (Setting s : controls) {
            Object value = values.get(s.id());
            if (!Objects.equals(value, original.get(s.id()))) s.setValue(value);
        }
    }
}
