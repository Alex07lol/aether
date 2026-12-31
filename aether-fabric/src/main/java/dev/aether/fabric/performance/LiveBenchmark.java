package dev.aether.fabric.performance;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.service.NotificationService;
import net.minecraft.client.Minecraft;
import org.lwjgl.input.Keyboard;
import java.io.*;
import java.nio.file.*;
import java.util.Locale;

public final class LiveBenchmark {
    private static boolean held;
    private static long[] samples;
    private static long start, previous;
    private static int count, width, height;
    private static Object world;
    private LiveBenchmark() {}

    public static void tick(Minecraft mc) {
        if (mc == null || !Keyboard.isCreated()) return;
        boolean down = Keyboard.isKeyDown(Keyboard.KEY_B)
                && (Keyboard.isKeyDown(Keyboard.KEY_LCONTROL) || Keyboard.isKeyDown(Keyboard.KEY_RCONTROL))
                && (Keyboard.isKeyDown(Keyboard.KEY_LSHIFT) || Keyboard.isKeyDown(Keyboard.KEY_RSHIFT));
        boolean trigger = down && !held;
        held = down;
        if (!trigger || mc.currentScreen != null || mc.theWorld == null || !mc.inGameHasFocus) return;
        if (samples != null) { cancel(); return; }
        samples = new long[131072];
        world = mc.theWorld;
        width = mc.displayWidth;
        height = mc.displayHeight;
        count = 0;
        start = System.nanoTime() + 3000000000L;
        previous = 0;
        notice("30 s benchmark starts in 3 s. Ctrl+Shift+B cancels.");
    }

    public static void frame(Minecraft mc) {
        if (samples == null) return;
        if (mc.theWorld != world || mc.currentScreen != null || !mc.inGameHasFocus
                || width != mc.displayWidth || height != mc.displayHeight) { cancel(); return; }
        long now = System.nanoTime();
        if (now < start) return;
        if (previous != 0 && now > previous) samples[count++] = now - previous;
        previous = now;
        if (count == 0 || (now - start < 30000000000L && count < samples.length)) return;
        final long[] data = samples;
        final int n = count;
        final File folder = new File(mc.mcDataDir, "aether-bench");
        final String info = (AetherFabricClient.isGlRendering() ? "OpenGL" : "Astatine")
                + " " + width + "x" + height + " frames=" + n;
        samples = null;
        world = null;
        java.util.concurrent.CompletableFuture.runAsync(() -> {
            FrameReport report = new FrameReport(data, n);
            System.out.println("[Aether][live] " + info + " " + report.summary());
            try {
                Files.createDirectories(folder.toPath());
                Path file = Files.createTempFile(folder.toPath(), "frames-", ".csv");
                try (BufferedWriter out = Files.newBufferedWriter(file)) {
                    out.write("# " + info + " " + report.summary() + "\nframe_index,frame_ms\n");
                    for (int i=0; i<n; i++) out.write(i + "," + (data[i]/1e6) + "\n");
                }
                notice(String.format(Locale.ROOT,"%.1f FPS, 1%% low %.1f, p99 %.2f ms. CSV in aether-bench",report.fps,report.low,report.p99));
            } catch (IOException e) {
                notice("CSV failed. See the game log for frame timings.");
            }
        });
    }

    private static void cancel() {
        samples = null;
        world = null;
        notice("Benchmark cancelled.");
    }

    private static void notice(String message) {
        NotificationService.push(NotificationService.Level.INFO, "Aether Benchmark", message, 3000L);
    }
}
