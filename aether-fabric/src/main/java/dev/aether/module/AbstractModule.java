package dev.aether.module;

import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.module.ClientModule.ModuleState;
import dev.aether.module.setting.Setting;
import dev.aether.fabric.config.FabricModuleConfig;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.lwjgl.input.Keyboard;

/**
 * Base class for all modules. Owns the module state, its settings, and the registry the client
 * initializer and the render sync use to find a module by id.
 */
public abstract class AbstractModule implements ClientModule {
    private final ModuleMetadata metadata;
    private final List<Setting<?>> settings = new ArrayList<Setting<?>>();
    private ModuleState state = ModuleState.DISABLED;

    private static final List<AbstractModule> REGISTERED_MODULES =
        Collections.synchronizedList(new ArrayList<AbstractModule>());

    protected AbstractModule(ModuleMetadata metadata) {
        this.metadata = metadata;
        REGISTERED_MODULES.add(this);
    }

    public static void registerModule(AbstractModule module) {
        if (module != null && !REGISTERED_MODULES.contains(module)) {
            REGISTERED_MODULES.add(module);
        }
    }

    /** Snapshot of every registered module, category then name order (for the module screen and HUD). */
    public static List<AbstractModule> modules() {
        List<AbstractModule> copy;
        synchronized (REGISTERED_MODULES) {
            copy = new ArrayList<AbstractModule>(REGISTERED_MODULES);
        }
        Collections.sort(copy, new java.util.Comparator<AbstractModule>() {
            @Override
            public int compare(AbstractModule a, AbstractModule b) {
                int byCategory = a.metadata().category().compareTo(b.metadata().category());
                return byCategory != 0 ? byCategory : a.metadata().name().compareTo(b.metadata().name());
            }
        });
        return copy;
    }

    /** The key that toggles this module, or {@link Keyboard#KEY_NONE} when it has none. */
    public int keybind() {
        return intValue("keybind", Keyboard.KEY_NONE);
    }

    /** The keybind as it is printed on keycaps (for example {@code RSHIFT}). */
    public String keybindName() {
        int key = keybind();
        return key == Keyboard.KEY_NONE ? "" : Keyboard.getKeyName(key);
    }

    /** Turns the module on if it is off and off if it is on. */
    public void toggle() {
        if (isEnabled()) {
            disable();
        } else {
            enable();
        }
    }

    public static AbstractModule getModule(String id) {
        for (AbstractModule module : REGISTERED_MODULES) {
            if (module.metadata().id().equals(id)) {
                return module;
            }
        }
        return null;
    }

    public ModuleMetadata metadata() {
        return metadata;
    }

    public ModuleState state() {
        return state;
    }

    /** True while the module is switched on. */
    public boolean isEnabled() {
        return state == ModuleState.ENABLED;
    }

    /** Reads an integer setting, falling back to {@code fallback} when it is missing. */
    public int intValue(String id, int fallback) {
        Object value = rawValue(id);
        return value instanceof Number ? ((Number) value).intValue() : fallback;
    }

    /** Reads a boolean setting, falling back to {@code fallback} when it is missing. */
    public boolean boolValue(String id, boolean fallback) {
        Object value = rawValue(id);
        return value instanceof Boolean ? ((Boolean) value).booleanValue() : fallback;
    }

    /** Reads a text or choice setting, falling back to {@code fallback} when it is missing. */
    public String stringValue(String id, String fallback) {
        Object value = rawValue(id);
        return value instanceof String ? (String) value : fallback;
    }

    /** Writes an integer setting and marks the config dirty when the value changes. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public void setNumberValue(String id, int value) {
        for (Setting<?> setting : settings) {
            if (setting.id().equals(id) && setting.value() instanceof Number) {
                ((Setting) setting).setValue(Integer.valueOf(value));
                FabricModuleConfig.changed();
                return;
            }
        }
    }

    private Object rawValue(String id) {
        for (Setting<?> setting : settings) {
            if (setting.id().equals(id)) {
                return setting.value();
            }
        }
        return null;
    }

    public void enable() {
        if (state != ModuleState.ENABLED) {
            state = ModuleState.ENABLED;
            onEnable();
            FabricModuleConfig.changed();
        }
    }

    public void disable() {
        if (state != ModuleState.DISABLED) {
            state = ModuleState.DISABLED;
            onDisable();
            FabricModuleConfig.changed();
        }
    }

    public List<Setting<?>> settings() {
        return Collections.unmodifiableList(settings);
    }

    protected final void addSetting(Setting<?> setting) {
        settings.add(setting);
    }

    protected final Setting<Boolean> addBool(String id, String label, boolean defaultValue) {
        Setting<Boolean> s = new Setting<Boolean>(id, label, Setting.SettingType.BOOLEAN, Boolean.valueOf(defaultValue));
        addSetting(s);
        return s;
    }

    protected final Setting<Integer> addNumber(String id, String label, int defaultValue) {
        Setting<Integer> s = new Setting<Integer>(id, label, Setting.SettingType.NUMBER, Integer.valueOf(defaultValue));
        addSetting(s);
        return s;
    }

    protected final Setting<Integer> addNumber(String id, String label, int defaultValue, int min, int max, int step) {
        return addNumber(id, label, defaultValue).range(min, max, step);
    }

    protected final Setting<String> addText(String id, String label, String defaultValue) {
        Setting<String> s = new Setting<String>(id, label, Setting.SettingType.TEXT, defaultValue);
        addSetting(s);
        return s;
    }

    protected final Setting<String> addChoice(String id, String label, String defaultValue) {
        Setting<String> s = new Setting<String>(id, label, Setting.SettingType.CHOICE, defaultValue);
        addSetting(s);
        return s;
    }

    protected final Setting<String> addChoice(String id, String label, String defaultValue, String... options) {
        return addChoice(id, label, defaultValue).choices(options);
    }

    protected final Setting<Integer> addColor(String id, String label, int defaultValue) {
        Setting<Integer> s = new Setting<Integer>(id, label, Setting.SettingType.COLOR, Integer.valueOf(defaultValue));
        addSetting(s);
        return s;
    }

    protected final Setting<Integer> addKeybind(String id, String label, int defaultValue) {
        Setting<Integer> s = new Setting<Integer>(id, label, Setting.SettingType.KEYBIND, Integer.valueOf(defaultValue));
        addSetting(s);
        return s;
    }

    protected void onEnable() {
    }

    protected void onDisable() {
    }
}
