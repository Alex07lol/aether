package dev.aether.fabric.compat;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.setting.Range;
import dev.aether.module.setting.Setting;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.lwjgl.input.Keyboard;
import org.polyfrost.oneconfig.api.config.v1.Config;
import org.polyfrost.oneconfig.api.config.v1.ConfigEntrypoint;
import org.polyfrost.oneconfig.api.config.v1.Property;
import org.polyfrost.oneconfig.api.config.v1.Properties;
import org.polyfrost.oneconfig.api.config.v1.Tree;
import org.polyfrost.oneconfig.api.config.v1.TreeBuilders;
import org.polyfrost.oneconfig.api.config.v1.Visualizer;
import org.polyfrost.oneconfig.api.ui.v1.OneConfigUI;
import org.polyfrost.oneconfig.internal.ThemeConfig;
import org.polyfrost.oneconfig.internal.ui.themes.PrefsSync;
import org.polyfrost.oneconfig.internal.ui.themes.ProviderKt;

/** Gives every Aether module a real OneConfig card and editable options. */
public final class AetherOneConfigEntrypoint implements ConfigEntrypoint {
    private static final float AETHER_UI_SCALE = 65f;
    private static final List<ModuleConfig> CONFIGS = new ArrayList<ModuleConfig>();

    @Override
    public void registerConfigs(Context context) {
        CONFIGS.clear();
        for (AbstractModule module : AbstractModule.modules()) {
            ModuleConfig config = new ModuleConfig(module);
            CONFIGS.add(config);
            context.register(config);
        }
    }

    public static void open() {
        for (ModuleConfig config : CONFIGS) config.syncFromModule();
        ThemeConfig.uiScale = AETHER_UI_SCALE;
        ProviderKt.setUiScalePercent(AETHER_UI_SCALE);
        PrefsSync.uiScale(AETHER_UI_SCALE);
        OneConfigUI.open();
    }

    private static final class ModuleConfig extends Config {
        private final AbstractModule module;
        private final Map<String, Property<?>> controls = new HashMap<String, Property<?>>();
        private boolean syncing;

        ModuleConfig(AbstractModule module) {
            super("aether_" + module.metadata().id().replace('.', '_'),
                module.metadata().name(), categoryFor(module.metadata().category()));
            this.module = module;
        }

        private static Category categoryFor(ModuleCategory category) {
            switch (category) {
                case GRAPHICS: return Category.GRAPHICS;
                case RENDER: return Category.RENDER;
                case PERFORMANCE: return Category.PERFORMANCE;
                case COMBAT:
                case PVP: return Category.PVP;
                case MOVEMENT: return Category.MOVEMENT;
                case COSMETICS: return Category.COSMETICS;
                case INTERFACE: return Category.INTERFACE;
                case HUD: return Category.HUD;
                case AUDIO: return Category.AUDIO;
                case ACCESSIBILITY: return Category.ACCESSIBILITY;
                case THEMES: return Category.THEMES;
                case PLAYER: return Category.QOL;
                default: return Category.OTHER;
            }
        }

        @Override
        protected Tree makeTree() {
            Tree tree = new Tree(id, title, module.metadata().description(), null);
            Property<Boolean> enabled = addSwitch(tree, "enabled", "Enabled",
                module.isEnabled(), module.metadata().description(), "General");
            enabled.addCallback(value -> {
                if (!syncing) {
                    if (value) module.enable(); else module.disable();
                }
                return false;
            });
            controls.put("enabled", enabled);
            for (Setting<?> setting : module.settings()) {
                // "enabled" is reserved for the card toggle. A legacy module option with the
                // same id would replace its property and make clicking the card appear inert.
                if (!"enabled".equals(setting.id())) addSetting(tree, setting);
            }
            return tree;
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        private void addSetting(Tree tree, Setting setting) {
            String key = setting.id();
            String description = setting.description() == null ? "" : setting.description();
            switch (setting.type()) {
                case BOOLEAN: {
                    Property<Boolean> control = addSwitch(tree, key, setting.label(),
                        (Boolean) setting.value(), description, "Settings");
                    control.addCallback(value -> update(setting, value));
                    controls.put(key, control);
                    break;
                }
                case NUMBER: {
                    Range range = setting.range();
                    float min = range == null ? 0 : range.min;
                    float max = range == null ? 100 : range.max;
                    float step = range == null ? 1 : range.step;
                    Property<Float> control = TreeBuilders.slider(tree, key, setting.label(),
                        ((Number) setting.value()).floatValue(), min, max, step, null,
                        description, "Settings", null);
                    control.addCallback(value -> update(setting, Math.round(value)));
                    controls.put(key, control);
                    break;
                }
                case CHOICE: {
                    List<String> choices = setting.choices();
                    if (choices == null || choices.isEmpty()) break;
                    int selected = Math.max(0, choices.indexOf(setting.value()));
                    Property<Integer> control = TreeBuilders.dropdown(tree, key,
                        setting.label(), selected, choices, java.util.Collections.emptyMap(),
                        description, "Settings", null);
                    control.addCallback(value -> update(setting,
                        choices.get(Math.max(0, Math.min(choices.size() - 1, value)))));
                    controls.put(key, control);
                    break;
                }
                case TEXT:
                case COLOR:
                case KEYBIND: {
                    String initial = displayValue(setting);
                    Property<String> control = TreeBuilders.text(tree, key, setting.label(),
                        initial, null, false, null, description, "Settings", null);
                    control.addCallback(value -> {
                        if (syncing) return false;
                        Object parsed = parseText(setting, value);
                        if (parsed == null) return true;
                        return update(setting, parsed);
                    });
                    controls.put(key, control);
                    break;
                }
                default:
                    break;
            }
        }

        private static Property<Boolean> addSwitch(Tree tree, String id, String label,
                                                    boolean value, String description, String category) {
            Property<Boolean> control = Properties.simple(id, label, description,
                Boolean.valueOf(value), Boolean.class);
            control.addMetadata("visualizer", Visualizer.SwitchVisualizer.class);
            control.addMetadata("category", category);
            tree.put(control);
            return control;
        }

        @SuppressWarnings({"rawtypes", "unchecked"})
        private boolean update(Setting setting, Object value) {
            if (!syncing) {
                setting.setValue(value);
                FabricModuleConfig.changed();
            }
            return false;
        }

        private static Object parseText(Setting<?> setting, String value) {
            try {
                if (setting.type() == Setting.SettingType.COLOR) {
                    String hex = value.startsWith("#") ? value.substring(1) : value;
                    return (int) Long.parseLong(hex, 16);
                }
                if (setting.type() == Setting.SettingType.KEYBIND) {
                    int code = Keyboard.getKeyIndex(value.toUpperCase(java.util.Locale.ROOT));
                    return code == Keyboard.KEY_NONE && !"NONE".equalsIgnoreCase(value)
                        ? null : code;
                }
                return value;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }

        private static String displayValue(Setting<?> setting) {
            if (setting.type() == Setting.SettingType.COLOR) {
                return String.format("#%08X", (Integer) setting.value());
            }
            if (setting.type() == Setting.SettingType.KEYBIND) {
                return Keyboard.getKeyName((Integer) setting.value());
            }
            return String.valueOf(setting.value());
        }

        @SuppressWarnings({"unchecked", "rawtypes"})
        void syncFromModule() {
            if (controls.isEmpty()) return;
            syncing = true;
            try {
                ((Property<Boolean>) controls.get("enabled")).set(module.isEnabled());
                for (Setting<?> setting : module.settings()) {
                    if ("enabled".equals(setting.id())) continue;
                    Property control = controls.get(setting.id());
                    if (control == null) continue;
                    switch (setting.type()) {
                        case NUMBER:
                            control.set(((Number) setting.value()).floatValue());
                            break;
                        case CHOICE:
                            control.set(Math.max(0, setting.choices().indexOf(setting.value())));
                            break;
                        case COLOR:
                        case KEYBIND:
                        case TEXT:
                            control.set(displayValue(setting));
                            break;
                        default:
                            control.set(setting.value());
                    }
                }
            } finally {
                syncing = false;
            }
        }
    }
}
