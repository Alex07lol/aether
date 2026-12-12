package dev.aether.launcher;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/** The launcher's remembered settings, stored as a properties file in the game folder. */
public final class LauncherConfig {

    public static final String FILE_NAME = "aether-launcher.properties";

    public int heapMb = 2048;
    public int width = 854;
    public int height = 480;
    public String username = "Player";
    public String javaHome = "";
    public String extraJvm = "";
    public String extraGame = "";
    public boolean safeMode = false;
    /** Renderer profile selected in the launcher. Astatine is present only in Vulkan mode. */
    public String renderer = "opengl";

    public static LauncherConfig load(Path file) {
        LauncherConfig config = new LauncherConfig();
        if (!Files.isRegularFile(file)) {
            return config;
        }
        Properties properties = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            properties.load(in);
        } catch (IOException unreadable) {
            return config;
        }
        config.heapMb = intOr(properties.getProperty("heapMb"), config.heapMb);
        config.width = intOr(properties.getProperty("width"), config.width);
        config.height = intOr(properties.getProperty("height"), config.height);
        config.username = properties.getProperty("username", config.username);
        config.javaHome = properties.getProperty("javaHome", config.javaHome);
        config.extraJvm = properties.getProperty("extraJvm", config.extraJvm);
        config.extraGame = properties.getProperty("extraGame", config.extraGame);
        config.safeMode = Boolean.parseBoolean(properties.getProperty("safeMode", "false"));
        String renderer = properties.getProperty("renderer", "opengl").trim().toLowerCase(java.util.Locale.ROOT);
        config.renderer = "vulkan".equals(renderer) ? "vulkan" : "opengl";
        return config;
    }

    public void save(Path file) {
        Properties properties = new Properties();
        properties.setProperty("heapMb", Integer.toString(heapMb));
        properties.setProperty("width", Integer.toString(width));
        properties.setProperty("height", Integer.toString(height));
        properties.setProperty("username", username == null ? "Player" : username);
        properties.setProperty("javaHome", javaHome == null ? "" : javaHome);
        properties.setProperty("extraJvm", extraJvm == null ? "" : extraJvm);
        properties.setProperty("extraGame", extraGame == null ? "" : extraGame);
        properties.setProperty("safeMode", Boolean.toString(safeMode));
        properties.setProperty("renderer", "vulkan".equals(renderer) ? "vulkan" : "opengl");
        try {
            Files.createDirectories(file.getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                properties.store(out, "Aether launcher settings");
            }
        } catch (IOException unwritable) {
            // Settings simply are not remembered; the game still launches.
        }
    }

    private static int intOr(String value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException notANumber) {
            return fallback;
        }
    }
}
