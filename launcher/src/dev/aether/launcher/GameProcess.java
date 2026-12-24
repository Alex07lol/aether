package dev.aether.launcher;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.Locale;

/**
 * Builds the exact command line for the bundled install and runs it, streaming the game's output
 * back to the launcher.
 */
public final class GameProcess {

    public interface Listener {
        void line(String line);

        void exited(int code);
    }

    private Process process;

    public boolean running() {
        return process != null && process.isAlive();
    }

    /** The command line the launcher would run for these settings; used by the UI and self-test. */
    public static List<String> command(Path javaExe, Path gameDir, int heapMb, int width, int height,
                                       String username, boolean safeMode, List<String> extraJvm,
                                       List<String> extraGame) {
        return command(javaExe, gameDir, heapMb, width, height, username, safeMode, "opengl", extraJvm, extraGame);
    }

    public static List<String> command(Path javaExe, Path gameDir, int heapMb, int width, int height,
                                       String username, boolean safeMode, String renderer, List<String> extraJvm,
                                       List<String> extraGame) {
        return command(javaExe, gameDir, heapMb, width, height, username, offlineUuid(username), "0",
            safeMode, renderer, extraJvm, extraGame);
    }

    public static List<String> command(Path javaExe, Path gameDir, int heapMb, int width, int height,
                                       String username, String uuid, String accessToken,
                                       boolean safeMode, String renderer, List<String> extraJvm,
                                       List<String> extraGame) {
        String cleanUser = username == null || username.trim().isEmpty() ? "Player" : username.trim();
        String effectiveUuid = (uuid == null || uuid.trim().isEmpty()) ? offlineUuid(cleanUser) : uuid.trim();
        String effectiveToken = (accessToken == null || accessToken.trim().isEmpty()) ? "0" : accessToken.trim();
        if (!effectiveUuid.equals(offlineUuid(cleanUser)) && "0".equals(effectiveToken)) {
            throw new IllegalStateException("Authenticated account requires a valid access token");
        }
        List<String> command = new ArrayList<>();
        command.add(javaExe.toAbsolutePath().toString());
        command.add("-Xms" + Math.max(256, Math.min(heapMb, 1024)) + "M");
        command.add("-Xmx" + heapMb + "M");
        if (JavaHomes.isWindows()) {
            command.add("--enable-native-access=ALL-UNNAMED");
        }
        command.add("-Djava.library.path=" + gameDir.resolve("natives").toAbsolutePath());
        command.add("-DFabricMcEmu=net.minecraft.client.main.Main");
        command.add("-Daether.renderer=" + ("vulkan".equalsIgnoreCase(renderer) ? "vulkan" : "opengl"));
        if (safeMode) {
            command.add("-Daether.safeMode=true");
        }
        command.addAll(extraJvm);
        command.add("-cp");
        command.add(gameDir.resolve("lib").toAbsolutePath() + java.io.File.separator + "*");
        command.add("net.fabricmc.loader.impl.launch.knot.KnotClient");
        command.add("--gameDir");
        command.add(gameDir.toAbsolutePath().toString());
        command.add("--assetsDir");
        command.add(gameDir.resolve("assets").toAbsolutePath().toString());
        command.add("--assetIndex");
        command.add("1.8");
        command.add("--username");
        command.add(cleanUser);
        command.add("--uuid");
        command.add(effectiveUuid);
        command.add("--accessToken");
        command.add(effectiveToken);
        command.add("--version");
        command.add("1.8.9");
        command.add("--width");
        command.add(Integer.toString(width));
        command.add("--height");
        command.add(Integer.toString(height));
        command.addAll(extraGame);
        return command;
    }

    /** The same offline UUID Minecraft derives for a name, so worlds keep their player data. */
    public static String offlineUuid(String username) {
        String name = username == null || username.trim().isEmpty() ? "Player" : username.trim();
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)).toString();
    }

    /** Masks credential-like launch argument values before a command is written to a log. */
    public static String redactedCommand(List<String> command) {
        List<String> safe = new ArrayList<>(command.size());
        boolean redactNext = false;
        for (String argument : command) {
            if (redactNext) {
                safe.add("<redacted>");
                redactNext = false;
                continue;
            }
            String lower = argument.toLowerCase(Locale.ROOT);
            int separator = argument.indexOf('=');
            String key = separator < 0 ? lower : lower.substring(0, separator);
            boolean credential = key.contains("token") || key.contains("password") || key.contains("secret");
            if (credential && separator >= 0) safe.add(argument.substring(0, separator + 1) + "<redacted>");
            else {
                safe.add(argument);
                redactNext = credential;
            }
        }
        return String.join(" ", safe);
    }

    public void start(List<String> command, Path workingDirectory, Listener listener) throws IOException {
        if (running()) {
            throw new IllegalStateException("A game session is already running");
        }
        ProcessBuilder builder = new ProcessBuilder(command);
        builder.directory(workingDirectory.toFile());
        builder.redirectErrorStream(true);
        process = builder.start();

        Thread reader = new Thread(() -> {
            try (BufferedReader out = new BufferedReader(
                new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = out.readLine()) != null) {
                    listener.line(line);
                }
            } catch (IOException closed) {
                // Process exited while reading; the wait below reports the code.
            }
            int code;
            try {
                code = process.waitFor();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                code = -1;
            }
            listener.exited(code);
        }, "aether-game-output");
        reader.setDaemon(true);
        reader.start();
    }

    public void stop() {
        Process running = process;
        if (running != null && running.isAlive()) {
            running.destroy();
            try {
                if (!running.waitFor(5, java.util.concurrent.TimeUnit.SECONDS)) {
                    running.destroyForcibly();
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    public static List<String> splitArguments(String text) {
        if (text == null || text.trim().isEmpty()) {
            return new ArrayList<>();
        }
        return Arrays.asList(text.trim().split("\\s+"));
    }
}
