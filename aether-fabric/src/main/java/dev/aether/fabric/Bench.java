package dev.aether.fabric;

import net.minecraft.client.Minecraft;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CapeModule;
import dev.aether.module.setting.Setting;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import net.minecraft.util.EnumParticleTypes;

/**
 * Reproducible in-game frame-rate measurement for renderer comparisons.
 * <p>
 * Enabled with {@code AETHER_BENCH=<seconds>}: loads the existing {@code aether-autoworld} save,
 * waits for the terrain to settle, then reports the average/minimum/maximum debug FPS over the
 * window and exits. Only active when the variable is set, so normal play is untouched.
 */
public final class Bench {

    private static final String ENV = System.getenv("AETHER_BENCH");
    private static final int SECONDS = parseSeconds(ENV);
    private static final boolean ENABLED = ENV != null && SECONDS > 0;
    private static final boolean PARTICLE_SCENARIO =
        "particles".equalsIgnoreCase(System.getenv("AETHER_BENCH_SCENARIO"));
    private static final int TARGET_WIDTH = 1920;
    private static final int TARGET_HEIGHT = 1080;
    private static final String[] PROFILE_IDS = {"fps_optimizer", "entity_culling",
        "entity_tick_cull", "particle_cull", "item_model_cache",
        "particle_details", "texture_animations"};

    private static final int MENU_TICKS = 100;
    // The scene has to be fully streamed before measuring: chunks arrive for several seconds after
    // a world loads, and a window that starts early compares different amounts of geometry.
    private static final int MIN_WARMUP_TICKS = 300;
    private static final int STABLE_TICKS = 60;
    private static final int MAX_WARMUP_TICKS = 900;

    private static final int WAIT_MENU = 0;
    private static final int LOADING = 1;
    private static final int WARMUP = 2;
    private static final int MEASURING = 3;

    private static int ticks;
    private static int state = WAIT_MENU;
    private static int loadedTick;
    private static int lastChunkCount = -1;
    private static int stableSince;
    private static long startMs;

    private static long fpsSum;
    private static int fpsSamples;
    private static int fpsMin = Integer.MAX_VALUE;
    private static int fpsMax;

    private Bench() {
    }

    /** Called once per client tick, before the module settings are published. */
    public static void tick() {
        if (!ENABLED) {
            return;
        }
        ticks++;
        Minecraft mc = Minecraft.getMinecraft();
        switch (state) {
            case WAIT_MENU:
                if (ticks > MENU_TICKS && mc.theWorld == null && mc.currentScreen != null) {
                    applyProfile();
                    try {
                        if (mc.isFullScreen()) mc.toggleFullscreen();
                        Display.setDisplayMode(new DisplayMode(TARGET_WIDTH, TARGET_HEIGHT));
                    } catch (LWJGLException error) {
                        throw new IllegalStateException("Could not set benchmark window size", error);
                    }
                    mc.gameSettings.renderDistanceChunks = 12;
                    // Otherwise a singleplayer run pauses (and stops rendering) whenever another
                    // window takes focus, which silently changes the scene mid-measurement.
                    mc.gameSettings.pauseOnLostFocus = false;
                    System.out.println("[Aether][bench] loading aether-autoworld (view distance "
                        + mc.gameSettings.renderDistanceChunks + ")");
                    mc.launchIntegratedServer("aether-autoworld", "Aether Bench", null);
                    state = LOADING;
                }
                break;
            case LOADING:
                if (mc.theWorld != null && mc.currentScreen == null) {
                    mc.theWorld.setWorldTime(6000L);
                    loadedTick = ticks;
                    state = WARMUP;
                    System.out.println("[Aether][bench] world loaded");
                }
                break;
            case WARMUP:
                holdCamera(mc);
                spawnParticles(mc);
                int chunks = mc.theWorld.getChunkProvider().getLoadedChunkCount();
                if (chunks != lastChunkCount) {
                    lastChunkCount = chunks;
                    stableSince = ticks;
                }
                boolean settled = ticks - stableSince >= STABLE_TICKS;
                boolean warmedUp = ticks - loadedTick >= MIN_WARMUP_TICKS;
                boolean timedOut = ticks - loadedTick >= MAX_WARMUP_TICKS;
                if ((warmedUp && settled) || timedOut) {
                    startMs = System.currentTimeMillis();
                    state = MEASURING;
                    System.out.println("[Aether][bench] start (chunks=" + chunks
                        + " settled=" + settled + ")");
                }
                break;
            case MEASURING:
                holdCamera(mc);
                spawnParticles(mc);
                if (mc.currentScreen instanceof net.minecraft.client.gui.GuiIngameMenu) {
                    mc.displayGuiScreen(null);
                }
                int fps = Minecraft.getDebugFPS();
                if (fps > 0) {
                    fpsSum += fps;
                    fpsSamples++;
                    fpsMin = Math.min(fpsMin, fps);
                    fpsMax = Math.max(fpsMax, fps);
                }
                long elapsed = System.currentTimeMillis() - startMs;
                if (elapsed >= SECONDS * 1000L) {
                    report(mc);
                }
                break;
            default:
                break;
        }
    }

    /** Keeps the camera still and level so every configuration renders the same view. */
    private static void holdCamera(Minecraft mc) {
        if (mc.thePlayer == null) {
            return;
        }
        mc.thePlayer.motionX = 0.0;
        mc.thePlayer.motionY = 0.0;
        mc.thePlayer.motionZ = 0.0;
        mc.thePlayer.rotationYaw = 45.0f;
        mc.thePlayer.rotationPitch = 20.0f;
        if (!mc.thePlayer.capabilities.isFlying) {
            mc.thePlayer.capabilities.allowFlying = true;
            mc.thePlayer.capabilities.isFlying = true;
        }
    }

    private static void report(Minecraft mc) {
        state = 99;
        if ("1".equals(System.getenv("AETHER_BENCH_SHOT"))) {
            net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir,
                "aether-world.png", mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
        }
        if (mc.displayWidth != TARGET_WIDTH || mc.displayHeight != TARGET_HEIGHT) {
            System.err.println("[Aether][bench] invalid resolution " + mc.displayWidth + "x"
                + mc.displayHeight + ", expected " + TARGET_WIDTH + "x" + TARGET_HEIGHT);
            System.err.flush();
            Runtime.getRuntime().halt(2);
        }
        String cfg = System.getenv("AETHER_BENCH_CFG");
        boolean optimized = isOptimizedProfile();
        if ("off".equalsIgnoreCase(cfg) || "default".equalsIgnoreCase(cfg)) {
            AbstractModule cape = AbstractModule.getModule(CapeModule.ID);
            boolean defaultProfile = "default".equalsIgnoreCase(cfg);
            for (AbstractModule module : AbstractModule.modules()) {
                boolean expected = defaultProfile && module == cape;
                if (module.isEnabled() != expected) {
                    System.err.println("[Aether][bench] invalid profile state for "
                        + module.metadata().id() + " (expected " + expected + ")");
                    System.err.flush();
                    Runtime.getRuntime().halt(2);
                }
            }
        }
        for (String id : PROFILE_IDS) {
            AbstractModule module = AbstractModule.getModule(id);
            boolean expected = PARTICLE_SCENARIO
                ? (id.equals("particle_details") && optimized) : optimized;
            if (module == null || module.isEnabled() != expected) {
                System.err.println("[Aether][bench] invalid profile state for " + id);
                System.err.flush();
                Runtime.getRuntime().halt(2);
            }
        }
        if ("1".equals(System.getenv("AETHER_BENCH_EDGE"))) {
            AbstractModule edge = AbstractModule.getModule("edge_smoothing");
            if (edge == null || !edge.isEnabled()) {
                System.err.println("[Aether][bench] edge smoothing did not stay enabled");
                System.err.flush();
                Runtime.getRuntime().halt(2);
            }
        }
        if ("1".equals(System.getenv("AETHER_BENCH_MODEL_MEMORY"))) {
            AbstractModule memory = AbstractModule.getModule("model_memory");
            if (memory == null || !memory.isEnabled()) {
                System.err.println("[Aether][bench] model memory did not stay enabled");
                System.err.flush();
                Runtime.getRuntime().halt(2);
            }
        }
        double avg = fpsSamples == 0 ? 0.0 : (double) fpsSum / fpsSamples;
        int enabledCount = 0;
        for (AbstractModule module : AbstractModule.modules()) {
            if (module.isEnabled()) enabledCount++;
        }
        System.out.println("[Aether][bench] result cfg=" + (cfg == null ? "default" : cfg)
            + " scenario=" + (PARTICLE_SCENARIO ? "particles" : "static")
            + " avg=" + String.format(java.util.Locale.ROOT, "%.1f", avg)
            + " min=" + (fpsMin == Integer.MAX_VALUE ? 0 : fpsMin)
            + " max=" + fpsMax
            + " samples=" + fpsSamples
            + " enabled=" + enabledCount
            + " resolution=" + mc.displayWidth + "x" + mc.displayHeight
            + " chunks=" + mc.theWorld.getChunkProvider().getLoadedChunkCount());
        System.out.flush();
        // No save is wanted from a measurement run, and the client must exit on its own so the
        // calling script can move on to the next configuration.
        Runtime.getRuntime().halt(0);
    }

    /** Applies the test state after Aether has loaded its saved module preferences. */
    @SuppressWarnings("unchecked")
    private static void applyProfile() {
        String cfg = System.getenv("AETHER_BENCH_CFG");
        if ("off".equalsIgnoreCase(cfg)) {
            for (AbstractModule module : AbstractModule.modules()) {
                module.disable();
            }
            System.out.println("[Aether][bench] profile off: all modules disabled");
            return;
        }
        if ("default".equalsIgnoreCase(cfg)) {
            for (AbstractModule module : AbstractModule.modules()) {
                module.disable();
            }
            AbstractModule cape = AbstractModule.getModule(CapeModule.ID);
            if (cape != null) {
                cape.enable();
            }
            System.out.println("[Aether][bench] profile default: only shipped default modules");
            return;
        }
        boolean optimized = isOptimizedProfile();
        for (String id : PROFILE_IDS) {
            AbstractModule module = AbstractModule.getModule(id);
            if (module == null) throw new IllegalStateException("Missing benchmark module " + id);
            boolean enabled = PARTICLE_SCENARIO
                ? (id.equals("particle_details") && optimized) : optimized;
            if (enabled) module.enable(); else module.disable();
            if (optimized && (id.equals("particle_details") || id.equals("texture_animations"))) {
                for (Setting<?> setting : module.settings()) {
                    if (setting.value() instanceof Boolean) {
                        ((Setting<Boolean>) setting).setValue(Boolean.FALSE);
                    }
                }
            }
            System.out.println("[Aether][bench] profile " + id + "=" + module.isEnabled());
        }
        if ("1".equals(System.getenv("AETHER_BENCH_EDGE"))) {
            AbstractModule edge = AbstractModule.getModule("edge_smoothing");
            if (edge == null) throw new IllegalStateException("Missing edge smoothing module");
            edge.enable();
            System.out.println("[Aether][bench] profile edge_smoothing=" + edge.isEnabled());
        }
        if ("1".equals(System.getenv("AETHER_BENCH_MODEL_MEMORY"))) {
            AbstractModule memory = AbstractModule.getModule("model_memory");
            if (memory == null) throw new IllegalStateException("Missing model-memory module");
            memory.enable();
            System.out.println("[Aether][bench] profile model_memory=" + memory.isEnabled());
        }
    }

    private static boolean isOptimizedProfile() {
        String name = System.getenv("AETHER_BENCH_CFG");
        return name != null && name.startsWith("optimized");
    }

    /** Fixed, deliberately heavy smoke workload; the same spawns run in both profiles. */
    private static void spawnParticles(Minecraft mc) {
        if (!PARTICLE_SCENARIO || mc.thePlayer == null || mc.effectRenderer == null) return;
        int particleId = EnumParticleTypes.SMOKE_NORMAL.getParticleID();
        for (int i = 0; i < 50; i++) {
            double x = mc.thePlayer.posX + (i % 10 - 5) * 0.35;
            double y = mc.thePlayer.posY + 1.0 + (i / 10) * 0.25;
            double z = mc.thePlayer.posZ + 2.5 + (i % 5) * 0.2;
            mc.effectRenderer.spawnEffectParticle(particleId, x, y, z, 0.0, 0.0, 0.0);
        }
    }

    private static int parseSeconds(String value) {
        if (value == null) {
            return 0;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
