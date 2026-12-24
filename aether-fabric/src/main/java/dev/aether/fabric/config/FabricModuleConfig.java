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
        Properties values = new Properties();
        for (AbstractModule module : AbstractModule.modules()) {
            String prefix = module.metadata().id() + ".";
            values.setProperty(prefix + "enabled", Boolean.toString(module.isEnabled()));
            for (Setting<?> setting : module.settings()) {
                Object value = setting.value();
                String serialized = setting.type() == Setting.SettingType.COLOR
                    ? Integer.toHexString((Integer) value) : String.valueOf(value);
                values.setProperty(prefix + setting.id(), serialized);
            }
        }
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
