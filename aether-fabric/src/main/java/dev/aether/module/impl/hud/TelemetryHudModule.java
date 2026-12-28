package dev.aether.module.impl.hud;

import dev.aether.fabric.service.CombatSessionTracker;
import dev.aether.fabric.service.FrametimeRingBuffer;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Locale;

/**
 * Shared telemetry HUD module supporting FPS/1%-low Graph, Frametime Graph (P50/P95/P99),
 * Ping/Jitter Graph, Session Stats, and System Resource Monitor using bounded primitive ring buffers.
 */
public final class TelemetryHudModule extends AbstractModule {

    public enum Mode {
        FPS_GRAPH("FPS Graph", "hud_fps_graph", 1, 52),
        FRAMETIME_GRAPH("Frametime Graph", "hud_frametime_graph", 1, 68),
        PING_GRAPH("Ping & Jitter Graph", "hud_ping_graph", 1, 82),
        SESSION_STATS("Session Stats", "hud_session_stats", 80, 12),
        SYSTEM_MONITOR("System Monitor", "hud_system_monitor", 80, 28);

        public final String displayName;
        public final String id;
        public final int defaultX;
        public final int defaultY;

        Mode(String displayName, String id, int defaultX, int defaultY) {
            this.displayName = displayName;
            this.id = id;
            this.defaultX = defaultX;
            this.defaultY = defaultY;
        }
    }

    private static final FrametimeRingBuffer FRAMETIME_RING = new FrametimeRingBuffer(240);
    private static final FrametimeRingBuffer PING_RING = new FrametimeRingBuffer(120);
    private static volatile int activeSampleConsumers;
    private static long lastFrameNs;

    private static final class GcBeans {
        static final List<GarbageCollectorMXBean> ALL = ManagementFactory.getGarbageCollectorMXBeans();
    }

    private final Mode mode;

    public TelemetryHudModule(Mode mode) {
        super(ModuleMetadata.builder(mode.id, mode.displayName)
            .category(ModuleCategory.HUD)
            .description("Live " + mode.displayName.toLowerCase(Locale.ROOT) + " using bounded ring buffers")
            .build());
        this.mode = mode;
        addNumber("xPercent", "Horizontal Position", mode.defaultX, 0, 100, 1);
        addNumber("yPercent", "Vertical Position", mode.defaultY, 0, 100, 1);
        addNumber("scalePercent", "Scale (%)", 100, 50, 200, 10);
        addColor("color", "Accent Color", 0xFF6495ED);
        addBool("background", "Background", true);
    }

    public Mode mode() { return mode; }

    @Override
    protected void onEnable() {
        if (mode == Mode.FPS_GRAPH || mode == Mode.FRAMETIME_GRAPH) {
            activeSampleConsumers++;
        }
    }

    @Override
    protected void onDisable() {
        if (mode == Mode.PING_GRAPH) PING_RING.clear();
        if (mode == Mode.FPS_GRAPH || mode == Mode.FRAMETIME_GRAPH) {
            activeSampleConsumers = Math.max(0, activeSampleConsumers - 1);
        }
    }

    public static void recordFrameSample() {
        if (activeSampleConsumers <= 0) {
            lastFrameNs = 0L;
            return;
        }
        long now = System.nanoTime();
        if (lastFrameNs != 0L) {
            double ms = (now - lastFrameNs) / 1_000_000.0D;
            FRAMETIME_RING.record(ms);
        }
        lastFrameNs = now;
    }

    public static void recordPingSample(double pingMs) {
        if (pingMs >= 0.0D) {
            PING_RING.record(pingMs);
        }
    }

    public static FrametimeRingBuffer frametimeRing() { return FRAMETIME_RING; }
    public static FrametimeRingBuffer pingRing() { return PING_RING; }

    public String summaryLine() {
        switch (mode) {
            case FPS_GRAPH: {
                double avgMs = FRAMETIME_RING.average();
                int avgFps = avgMs > 0.001D ? (int) Math.round(1000.0D / avgMs) : 0;
                int low1 = (int) Math.round(FRAMETIME_RING.lowFps(0.01D));
                int low01 = (int) Math.round(FRAMETIME_RING.lowFps(0.001D));
                return "FPS " + avgFps + " | 1%: " + low1 + " | 0.1%: " + low01;
            }
            case FRAMETIME_GRAPH:
                return String.format(Locale.ROOT, "FT %.1fms | P95 %.1f | P99 %.1f",
                    FRAMETIME_RING.latest(), FRAMETIME_RING.percentile(0.95D), FRAMETIME_RING.percentile(0.99D));
            case PING_GRAPH:
                return String.format(Locale.ROOT, "Ping %.0fms | Jitter %.1fms | P99 %.0f",
                    PING_RING.latest(), PING_RING.jitter(), PING_RING.percentile(0.99D));
            case SESSION_STATS:
                return String.format(Locale.ROOT, "K %d / D %d (%.2f) | Streak %d | %.0fm",
                    CombatSessionTracker.kills(), CombatSessionTracker.deaths(), CombatSessionTracker.kdr(),
                    CombatSessionTracker.currentStreak(), CombatSessionTracker.distanceTravelled());
            case SYSTEM_MONITOR: {
                Runtime rt = Runtime.getRuntime();
                long usedMb = (rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L);
                long maxMb = rt.maxMemory() / (1024L * 1024L);
                long gcCount = 0L;
                List<GarbageCollectorMXBean> gcs = GcBeans.ALL;
                for (int i = 0; i < gcs.size(); i++) {
                    long c = gcs.get(i).getCollectionCount();
                    if (c > 0) gcCount += c;
                }
                return "Heap " + usedMb + "/" + maxMb + "MB | GC " + gcCount;
            }
            default:
                return "";
        }
    }
}
