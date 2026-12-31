package dev.aether.fabric.config;

import dev.aether.module.AbstractModule;
import dev.aether.module.setting.Setting;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Properties;

/** Persists Fabric module states and settings in the game directory. */
public final class FabricModuleConfig {
    private static final long SAVE_DELAY_NANOS = 300_000_000L;
    private static Path file;
    private static boolean loading;
    private static final Properties profiles = new Properties();
    private static Properties global;
    private static String active, lastAddress;
    private static boolean lastEnabled;

    private static boolean scoped(AbstractModule m) {
        switch (m.metadata().category()) {
            case HUD: case GRAPHICS: return true;
            default: return false;
        }
    }

    private static Properties snapshot(boolean onlyScoped) {
        Properties values = new Properties();
        for (AbstractModule module : AbstractModule.modules()) {
            if (onlyScoped && !scoped(module)) continue;
            String prefix = module.metadata().id() + ".";
            values.setProperty(prefix + "enabled", Boolean.toString(module.isEnabled()));
            for (Setting<?> setting : module.settings()) {
                Object value = setting.value();
                values.setProperty(prefix + setting.id(), setting.type() == Setting.SettingType.COLOR
                        ? Integer.toHexString((Integer) value) : String.valueOf(value));
            }
        }
        return values;
    }

    private static void remember() {
        Properties current = snapshot(true);
        for (String key : current.stringPropertyNames()) profiles.setProperty(active + key, current.getProperty(key));
    }

    public static synchronized void switchServer(String address) {
        if (file == null) return;
        AbstractModule module = AbstractModule.getModule("server_profiles");
        boolean enabled = module != null && module.isEnabled();
        if (enabled == lastEnabled && java.util.Objects.equals(address, lastAddress)) return;
        lastEnabled = enabled;
        lastAddress = address;
        String next = enabled && address != null && !address.trim().isEmpty()
                ? "profile." + java.util.UUID.nameUUIDFromBytes(address.trim().toLowerCase(java.util.Locale.ROOT)
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8)) + "." : null;
        if (java.util.Objects.equals(active, next)) return;
        if (active == null) global = snapshot(true);
        else remember();
        active = next;
        loading = true;
        try {
            for (AbstractModule m : AbstractModule.modules()) {
                if (!scoped(m)) continue;
                String prefix = m.metadata().id() + ".";
                for (Setting<?> setting : m.settings()) {
                    String key = prefix + setting.id();
                    restore(setting, active == null ? global.getProperty(key)
                            : profiles.getProperty(active + key, global.getProperty(key)));
                }
                String key = prefix + "enabled";
                if (Boolean.parseBoolean(active == null ? global.getProperty(key)
                        : profiles.getProperty(active + key, global.getProperty(key)))) m.enable();
                else m.disable();
            }
        } finally {
            loading = false;
            if (active == null) global = null;
        }
        changed();
    }
    private static boolean dirty;
    private static long saveAfter;
    private static boolean shutdownHookInstalled;

    private FabricModuleConfig() {}

    public static void load(File gameDirectory) {
        if (gameDirectory == null) return;
        file = gameDirectory.toPath().resolve("config").resolve("aether-fabric.properties");
        if (!shutdownHookInstalled) {
            Runtime.getRuntime().addShutdownHook(new Thread(FabricModuleConfig::flush,
                "Aether config save"));
            shutdownHookInstalled = true;
        }
        Properties values = new Properties();
        if (!dev.aether.fabric.AetherFabricClient.isGlRendering()) {
            // The renderer is optional. Resolve its defaults once, before saved module overrides.
            try {
                Class<?> effects = Class.forName("yt.ren.astatine.backend.AstatinePostProcessor");
                values.putAll((Properties) effects.getMethod("defaults").invoke(null));
            } catch (ReflectiveOperationException | LinkageError unavailable) {
                System.err.println("[Aether] Using built-in effect defaults: " + unavailable);
            }
        }
        if (Files.isRegularFile(file)) {
            try (InputStream input = Files.newInputStream(file)) {
                values.load(input);
            } catch (IOException error) {
                System.err.println("[Aether] Could not load module settings: " + error.getMessage());
                return;
            }
        }
        profiles.clear();
        active = lastAddress = null;
        global = null;
        lastEnabled = false;
        for (String key : values.stringPropertyNames()) {
            if (key.startsWith("profile.")) profiles.setProperty(key, values.getProperty(key));
        }
        loading = true;
        try {
            for (AbstractModule module : AbstractModule.modules()) {
                String prefix = module.metadata().id() + ".";
                String enabled = values.getProperty(prefix + "enabled");
                if ("true".equalsIgnoreCase(enabled)) module.enable();
                if ("false".equalsIgnoreCase(enabled)) module.disable();
                for (Setting<?> setting : module.settings()) {
                    String value = values.getProperty(prefix + setting.id());
                    if (value != null) restore(setting, value);
                }
            }
        } finally {
            loading = false;
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void restore(Setting setting, String value) {
        try {
            switch (setting.type()) {
                case BOOLEAN:
                    if ("true".equalsIgnoreCase(value) || "false".equalsIgnoreCase(value)) {
                        setting.setValue(Boolean.valueOf(value));
                    }
                    break;
                case NUMBER:
                case KEYBIND:
                    setting.setValue(Integer.valueOf(value));
                    break;
                case COLOR:
                    setting.setValue((int) Long.parseLong(value, 16));
                    break;
                case TEXT:
                case CHOICE:
                    setting.setValue(value);
                    break;
                default:
                    break;
            }
        } catch (IllegalArgumentException ignored) {
            // A malformed entry affects only its own setting.
        }
    }

    public static synchronized void changed() {
        if (loading || file == null) return;
        dirty = true;
        saveAfter = System.nanoTime() + SAVE_DELAY_NANOS;
    }

    /** Called once per client tick; many slider updates become one atomic file write. */
    public static synchronized void tick() {
        if (dirty && System.nanoTime() - saveAfter >= 0L) flush();
    }

    /** Also runs during JVM shutdown so a quick exit does not discard a recent change. */
    public static synchronized void flush() {
        if (!dirty || file == null) return;
        Properties values = snapshot(false);
        if (active != null) {
            remember();
            values.putAll(global);
        }
        values.putAll(profiles);
        try {
            Files.createDirectories(file.getParent());
            Path temporary = Files.createTempFile(file.getParent(), "aether-", ".tmp");
            try {
                try (OutputStream output = Files.newOutputStream(temporary)) {
                    values.store(output, "Aether Fabric module settings");
                }
                try {
                    Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
                } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
            } finally {
                Files.deleteIfExists(temporary);
            }
            dirty = false;
        } catch (IOException error) {
            System.err.println("[Aether] Could not save module settings: " + error.getMessage());
        }
    }
}
