package dev.aether.fabric;

import net.minecraft.client.Minecraft;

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
        String cfg = System.getenv("AETHER_BENCH_CFG");
        double avg = fpsSamples == 0 ? 0.0 : (double) fpsSum / fpsSamples;
        System.out.println("[Aether][bench] result cfg=" + (cfg == null ? "default" : cfg)
            + " avg=" + String.format(java.util.Locale.ROOT, "%.1f", avg)
            + " min=" + (fpsMin == Integer.MAX_VALUE ? 0 : fpsMin)
            + " max=" + fpsMax
            + " samples=" + fpsSamples
            + " resolution=" + mc.displayWidth + "x" + mc.displayHeight
            + " chunks=" + mc.theWorld.getChunkProvider().getLoadedChunkCount());
        System.out.flush();
        // No save is wanted from a measurement run, and the client must exit on its own so the
        // calling script can move on to the next configuration.
        Runtime.getRuntime().halt(0);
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
