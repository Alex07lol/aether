package dev.aether.fabric.studio.audio;

import com.google.gson.*;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/** Select only one local PulseAudio sink input or Windows WASAPI loopback stream belonging to this game process. */
final class GameStream {
    private static volatile Path cachedWinHelper;

    private GameStream() {}

    static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    static int find(String json, String pid) throws IOException {
        int selected = -1;
        if (!pid.matches("[1-9][0-9]*")) throw new IOException("No local process ID");
        for (JsonElement element : new JsonParser().parse(json).getAsJsonArray()) {
            JsonObject entry = element.getAsJsonObject();
            JsonObject props = entry.getAsJsonObject("properties");
            if (props == null || !props.has("application.process.id")
                    || !pid.equals(props.get("application.process.id").getAsString())) continue;
            int index = Integer.parseInt(entry.get("index").getAsString());
            if (index < 0 || selected >= 0) throw new IOException("Ambiguous game output");
            selected = index;
        }
        if (selected < 0) throw new IOException("No game output");
        return selected;
    }

    static String[] command(int id) {
        if (id < 0) throw new IllegalArgumentException("Missing stream");
        return new String[]{"parec","--raw","--rate=48000","--channels=2","--format=s16le",
                "--latency-msec=30","--monitor-stream=" + id};
    }

    static Process start() throws IOException, InterruptedException {
        return start(true);
    }

    static Process start(boolean processOnly) throws IOException, InterruptedException {
        if (isWindows()) {
            return startWindowsWasapi(processOnly);
        }
        String pid = ManagementFactory.getRuntimeMXBean().getName().split("@",2)[0];
        JsonObject server = new JsonParser().parse(query("pactl","-f","json","info")).getAsJsonObject();
        if (!server.has("server_name") || !"pulseaudio".equalsIgnoreCase(server.get("server_name").getAsString()))
            throw new IOException("Game-only recording requires native PulseAudio");
        int id = find(query("pactl","-f","json","list","sink-inputs"),pid);
        return new ProcessBuilder(command(id)).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    }

    private static synchronized Path ensureWindowsHelper() throws IOException {
        if (cachedWinHelper != null && Files.isRegularFile(cachedWinHelper)) {
            return cachedWinHelper;
        }
        try (InputStream in = GameStream.class.getResourceAsStream("/assets/aether/native/win64/aether-audio.exe")) {
            if (in == null) throw new IOException("Bundled WASAPI audio helper missing");
            Path tmpDir = Paths.get(System.getProperty("java.io.tmpdir"), "aether-audio");
            Files.createDirectories(tmpDir);
            Path exe = tmpDir.resolve("aether-audio-win64-v2.exe");
            if (!Files.isRegularFile(exe) || Files.size(exe) == 0L) {
                Path part = tmpDir.resolve("aether-audio-win64-v2.tmp");
                Files.copy(in, part, StandardCopyOption.REPLACE_EXISTING);
                try {
                    Files.move(part, exe, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (IOException fallback) {
                    Files.move(part, exe, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            cachedWinHelper = exe;
            return exe;
        }
    }

    private static Process startWindowsWasapi(boolean processOnly) throws IOException {
        Path exe = ensureWindowsHelper();
        String pid = ManagementFactory.getRuntimeMXBean().getName().split("@", 2)[0];
        ProcessBuilder pb;
        if (processOnly && pid.matches("[1-9][0-9]*")) {
            pb = new ProcessBuilder(exe.toString(), "--pid", pid);
        } else {
            pb = new ProcessBuilder(exe.toString());
        }
        return pb.start();
    }

    private static String query(String... args) throws IOException, InterruptedException {
        Process list = new ProcessBuilder(args)
                .redirectError(ProcessBuilder.Redirect.INHERIT).start();
        try (InputStream in = list.getInputStream()) {
            ByteArrayOutputStream data = new ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            long deadline = System.nanoTime() + 850000000L;
            while (true) {
                if (System.nanoTime() > deadline || data.size() > 1048576) throw new IOException("Audio query limit");
                if (in.available() == 0 && list.isAlive()) { Thread.sleep(5); continue; }
                int n = in.read(buf);
                if (n < 0) break;
                data.write(buf,0,n);
            }
            if (!list.waitFor(100,TimeUnit.MILLISECONDS) || list.exitValue() != 0)
                throw new IOException("Cannot list playback streams");
            return new String(data.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            if (list.isAlive()) list.destroyForcibly();
        }
    }
}
