package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import dev.aether.fabric.performance.FramePressure;
import net.minecraft.client.Minecraft;

public final class AdaptiveModule extends AbstractModule {
    private static AdaptiveModule instance;
    private final FramePressure pressure = new FramePressure();
    private int target, chunk, interval, tileRange, particles;
    private boolean overlay;
    private int worldPercent = 100;

    public static int worldPercent() { return instance == null ? 100 : instance.worldPercent; }
    private int spawned;
    private String status = "";
    private long nextStatus;

    public AdaptiveModule() {
        super(ModuleMetadata.builder("adaptive_render", "Aether Adaptive")
                .category(ModuleCategory.PERFORMANCE)
                .description("Adjust visual work when frames miss your FPS target.").build());
        addChoice("preset", "Preset", "Balanced", "Balanced", "Integrated GPU");
        addNumber("target", "Target FPS", 60, 30, 240, 5);
        addBool("chunks", "Adaptive Chunk Uploads", true);
        addBool("animations", "Adaptive Animations", true);
        addBool("particles", "Adaptive Ambient Particles", true);
        addBool("tiles", "Distant Block Entity Culling", false);
        addNumber("range", "Block Entity Range", 64, 24, 128, 8);
        addBool("scaleWorld", "Dynamic World Resolution (GL)", false)
            .description("Reduce world resolution under sustained frame pressure. Keeps menus and HUD native.");
        addNumber("scaleFloor", "Minimum World Scale (%)", 80, 70, 95, 5);
        addBool("overlay", "Frame Budget HUD", false);
        instance = this;
    }

    private void clear() {
        pressure.reset();
        worldPercent = 100;
        chunk = interval = tileRange = particles = target = 0;
        overlay = false;
        nextStatus = 0;
        status = "";
    }
    @Override protected void onDisable() { clear(); }
    public static void frame(Minecraft mc) {
        AdaptiveModule m = instance;
        if (m == null || !m.isEnabled()) return;
        if (mc.theWorld == null || mc.thePlayer == null || mc.currentScreen != null
                || !mc.inGameHasFocus || mc.gameSettings == null) {
            m.clear();
            return;
        }
        int fps = Math.max(30, Math.min(240, m.intValue("target", 60)));
        int limit = mc.gameSettings.limitFramerate;
        if (limit > 0 && limit < 260) fps = Math.min(fps, limit);
        if (m.target != fps) { m.clear(); m.target = fps; }
        long now = System.nanoTime();
        m.pressure.frame(now, fps);
        boolean integrated = "Integrated GPU".equals(m.stringValue("preset", "Balanced"));
        int tier = Math.min(3, m.pressure.level() + (integrated ? 1 : 0));
        m.worldPercent = m.boolValue("scaleWorld", false)
                ? dev.aether.fabric.performance.WorldScale.percent(m.pressure.level(), m.intValue("scaleFloor", 80))
                : 100;
        m.chunk = tier > 0 && m.boolValue("chunks", true) ? 4 - tier : 0;
        m.interval = m.boolValue("animations", true) ? 1 + tier : 1;
        m.spawned = 0;
        m.particles = tier > 0 && m.boolValue("particles", true) ? 320 >> tier : 0;
        m.tileRange = m.boolValue("tiles", false) ? Math.max(24, m.intValue("range", 64) - 12 * tier) : 0;
        m.overlay = m.boolValue("overlay", false);
        if (m.overlay && now >= m.nextStatus) {
            m.nextStatus = now + 500_000_000L;
            m.status = String.format(java.util.Locale.ROOT, "%.1f ms / %.1f ms target | Load %d/3",
                    m.pressure.meanMs(), 1000.0 / fps, tier);
        }
    }
    public static int chunkMs() { return instance == null ? 0 : instance.chunk; }
    public static int animationInterval() { return instance == null ? 0 : instance.interval; }
    public static int tileRange() { return instance == null ? 0 : instance.tileRange; }
    public static String status() { return instance != null && instance.overlay ? instance.status : ""; }
    public static boolean skipAmbient() {
        if (instance == null || instance.particles == 0) return false;
        return instance.spawned++ >= instance.particles;
    }
}
