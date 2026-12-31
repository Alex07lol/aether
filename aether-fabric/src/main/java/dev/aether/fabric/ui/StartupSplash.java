package dev.aether.fabric.ui;

import java.awt.*;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import javax.swing.*;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;

/** Separate, non-focusable splash. The game thread only publishes milestones. */
public final class StartupSplash implements PreLaunchEntrypoint {
    public enum Stage {
        START("Starting Aether", .05), MODULES("Loading modules", .18),
        DISPLAY("Preparing renderer", .33), RESOURCES("Loading resource packs", .48),
        TEXTURES("Loading textures", .62), MODELS("Preparing models", .76),
        INTERFACE("Preparing interface", .91), READY("Ready", 1);
        final String label;
        final double fraction;
        Stage(String label, double fraction) { this.label=label; this.fraction=fraction; }
    }

    private static volatile Stage stage = Stage.START;
    private static volatile boolean stopped;
    private static volatile long firstFrameAt;

    @Override public void onPreLaunch() {
        if (Boolean.getBoolean("aether.safeMode") || Boolean.getBoolean("aether.noSplash")) return;
        try {
            Path game = FabricLoader.getInstance().getGameDir();
            Thread owner = Thread.currentThread();
            Thread loader = new Thread(() -> {
                try {
                    Appearance a = settings(game);
                    if (a.intro == Appearance.Intro.OFF || stopped || GraphicsEnvironment.isHeadless()) return;
                    StartupArt art = new StartupArt(a);
                    if (!stopped) EventQueue.invokeLater(() -> open(owner,art,a));
                } catch (RuntimeException | LinkageError | AWTError failure) { unavailable(failure); }
            }, "Aether splash assets");
            loader.setDaemon(true);
            loader.start();
        } catch (RuntimeException | LinkageError failure) { unavailable(failure); }
    }

    static Appearance settings(Path game) {
        try {
            Path file = game.resolve("aether/appearance.properties");
            if (Files.isRegularFile(file)) return Appearance.read(file,true);
        } catch (IOException | IllegalArgumentException ignored) {}
        Appearance defaults = new Appearance();
        Path config = game.resolve("config/aether-fabric.properties");
        if (Files.isRegularFile(config)) {
            try (InputStream in = Files.newInputStream(config)) {
                Properties values = new Properties();
                values.load(in);
                defaults.palette = values.getProperty("hud_global_style.clientTheme","");
            } catch (IOException | IllegalArgumentException ignored) {}
        }
        return defaults;
    }

    public static void advance(Stage next) {
        if (!stopped && next.ordinal() > stage.ordinal()) stage = next;
    }

    public static void ready() {
        advance(Stage.READY);
    }

    public static void firstFrame() {
        if (!stopped) {
            stage = Stage.READY;
            firstFrameAt = System.nanoTime();
            stopped = true;
        }
    }

    public static void stop() {
        firstFrameAt = 0;
        stopped = true;
    }

    private static void unavailable(Throwable error) {
        stop();
        System.err.println("[Aether] Startup window unavailable: " + error);
    }

    private static void open(Thread owner, StartupArt art, Appearance settings) {
        if (stopped || !owner.isAlive()) return;
        JWindow window = null;
        try {
            window = new JWindow();
            window.setFocusableWindowState(false);
            window.setAutoRequestFocus(false);
            window.setAlwaysOnTop(true);
            Panel panel = new Panel(owner,window,art,settings);
            window.setContentPane(panel);
            window.setSize(StartupArt.WIDTH,StartupArt.HEIGHT);
            window.setLocationRelativeTo(null);
            if (stopped) { window.dispose(); return; }
            window.setVisible(true);
            panel.timer.start();
        } catch (RuntimeException | LinkageError | AWTError failure) {
            unavailable(failure);
            if (window != null) window.dispose();
        }
    }

    private static final class Panel extends JPanel {
        final Timer timer;
        private final JWindow window;
        private final StartupArt art;
        private final Thread owner;
        private final long start = System.nanoTime();
        private final boolean animate;
        private final long fadeNanos;
        private long last = start, readyAt;
        private double progress;
        private Stage shown;

        Panel(Thread owner, JWindow window, StartupArt art, Appearance settings) {
            this.owner = owner;
            this.window = window;
            this.art = art;
            animate = settings.intro != Appearance.Intro.STATIC;
            fadeNanos = animate ? Math.min(180,settings.duration) * 1000000L : 0;
            timer = new Timer(animate ? Math.round(1000f/settings.startupFps) : 50, event -> tick());
            timer.setCoalesce(true);
        }

        private void tick() {
            long now = System.nanoTime();
            Stage next = stage;
            if (next == Stage.READY && readyAt == 0) readyAt = now;
            // Fade on the event thread only. Never hold back the first playable frame.
            long end = firstFrameAt;
            if (stopped && end != 0 && fadeNanos > 0 && now-end < fadeNanos) {
                shown = Stage.READY;
                progress = 1;
                try {
                    window.setOpacity((float)(1-StartupArt.ease((now-end)/(double)fadeNanos)));
                    repaint();
                    return;
                } catch (RuntimeException | AWTError unsupported) {
                    // Compositors without window opacity support get an immediate handoff.
                }
            }
            // A failed launch or a replaced game loop must never strand an always-on-top window.
            if (stopped || !owner.isAlive() || now-start > 120000000000L ||
                    (readyAt != 0 && now-readyAt > 1000000000L)) {
                timer.stop();
                window.dispose();
                return;
            }
            if (shown != next || progress < next.fraction || (animate && now-start < 1700000000L)) {
                shown = next;
                progress = animate ? Math.min(next.fraction, progress+(now-last)*1.8e-9) : next.fraction;
                repaint();
            }
            last = now;
        }

        @Override protected void paintComponent(Graphics graphics) {
            try {
                art.paint((Graphics2D)graphics,(System.nanoTime()-start)*1e-9,progress,
                        (shown == null ? stage : shown).label);
            } catch (RuntimeException | LinkageError | AWTError failure) { unavailable(failure); }
        }
    }
}
