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
    private static final boolean FLIGHT = "flight".equalsIgnoreCase(System.getenv("AETHER_BENCH_SCENARIO"));
    private static final boolean CROWD = "crowd".equalsIgnoreCase(System.getenv("AETHER_BENCH_SCENARIO"));
    private static final boolean FRAME_TIMING = FLIGHT || CROWD;
    private static double originX, originZ, altitude;
    private static int startTick, frames;
    private static long previousFrame, measuredNs;
    private static long[] intervals = new long[8192];

    public static void frame() {
        if (!ENABLED) {
            dev.aether.fabric.performance.LiveBenchmark.frame(Minecraft.getMinecraft());
            return;
        }
        if (state != MEASURING) return;
        long now = System.nanoTime();
        if (previousFrame != 0) {
            if (frames == intervals.length) intervals = java.util.Arrays.copyOf(intervals, frames * 2);
            intervals[frames++] = now - previousFrame;
            measuredNs += now - previousFrame;
        }
        previousFrame = now;
    }
    private static final int SECONDS = parseSeconds(ENV);
    private static final boolean ENABLED = ENV != null && SECONDS > 0;
    private static final boolean PARTICLE_SCENARIO =
        "particles".equalsIgnoreCase(System.getenv("AETHER_BENCH_SCENARIO"));
    private static final int TARGET_WIDTH = 1920;
    private static final int TARGET_HEIGHT = 1080;
    private static final String[] PROFILE_IDS = {"fps_optimizer", "entity_culling",
        "entity_tick_cull", "particle_cull", "item_model_cache",
        "particle_details", "texture_animations", "fast_clouds", "fast_weather",
        "leaf_culling"};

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
    private static final int WAIT_CAPTURE = 4;
    private static int captureTick;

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
            dev.aether.fabric.performance.LiveBenchmark.tick(Minecraft.getMinecraft());
            return;
        }
        ticks++;
        Minecraft mc = Minecraft.getMinecraft();
        switch (state) {
            case WAIT_MENU:
                if (ticks > MENU_TICKS && mc.theWorld == null && mc.currentScreen != null) {
                    applyProfile();
                    String preset=System.getenv("AETHER_VIDEO_PRESET");
                    if (preset!=null) {
                        dev.aether.fabric.graphics.VideoProfile.Preset.valueOf(preset).apply(mc);
                        if ("1".equals(System.getenv("AETHER_NATIVE_SCALE")))
                            dev.aether.fabric.graphics.VideoProfile.Option.SCALE.set(100);
                    }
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
                    if (Boolean.getBoolean("aether.verifyTerrain")) {
                        mc.thePlayer.inventory.mainInventory[mc.thePlayer.inventory.currentItem]=
                            new net.minecraft.item.ItemStack(net.minecraft.init.Blocks.torch);
                    }
                    if (FRAME_TIMING) {
                        originX = mc.thePlayer.posX;
                        originZ = mc.thePlayer.posZ;
                        altitude = mc.thePlayer.posY + 24;
                    }
                    loadedTick = ticks;
                    state = WARMUP;
                    System.out.println("[Aether][bench] world loaded");
                }
                break;
            case WARMUP:
                if (Boolean.getBoolean("aether.verifyMenu")) {
                    checkMenu(mc, ticks - loadedTick);
                    break;
                }
                holdCamera(mc);
                if (CROWD && ticks - loadedTick == 150) spawnCrowd(mc);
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
                    startTick = ticks;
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
                if (FRAME_TIMING ? ticks - startTick >= SECONDS * 20 : elapsed >= SECONDS * 1000L) {
                    report(mc);
                }
                break;
            case WAIT_CAPTURE:
                // Vulkan may defer the screenshot until the next completed frame.
                if (new java.io.File(mc.mcDataDir, "screenshots/aether-world.png").length() > 0) {
                    // Let the render thread release Vulkan before the JVM unloads its layers.
                    mc.shutdown();
                } else if (ticks - captureTick > 100) {
                    System.err.println("[Aether][bench] screenshot timed out");
                    Runtime.getRuntime().halt(3);
                }
                break;
            default:
                break;
        }
    }

    /** Client-only models keep the test independent of server and network speed. */
    private static void checkMenu(Minecraft mc, int age) {
        mc.gameSettings.thirdPersonView = 0;
        mc.gameSettings.hideGUI = false;
        mc.thePlayer.rotationPitch = 78;
        AbstractModule overlay = AbstractModule.getModule("block_overlay");
        if (age == 1) {
            if (!overlay.isEnabled()) overlay.enable();
            overlay.setBoolValue("outline", true);
            overlay.setBoolValue("fill", false);
            overlay.setNumberValue("thickness", 5);
            overlay.setNumberValue("color", 0xFF00FFFF);
            overlay.setNumberValue("fillColor", 0x8800FFFF);
        }
        if (age == 85) {
            System.out.println("[Aether] overlay target " + mc.objectMouseOver);
            shot(mc, "outline");
        }
        if (age == 94) overlay.setBoolValue("fill", true);
        if (age == 105) {
            if (mc.objectMouseOver == null || mc.objectMouseOver.typeOfHit != net.minecraft.util.MovingObjectPosition.MovingObjectType.BLOCK)
                throw new IllegalStateException("No overlay target");
            shot(mc, "overlay");
        }
        if (age == 112) {
            mc.displayGuiScreen(new dev.aether.fabric.ui.AetherModsScreen(null));
        }
        if (age == 126) shot(mc, "mods");
        if (age == 134) {
            dev.aether.fabric.ui.AetherModsScreen menu = (dev.aether.fabric.ui.AetherModsScreen) mc.currentScreen;
            menu.probeClick(385, 158);
            menu.probeClick(96, 145);
        }
        if (age == 148 || age == 166) {
            if (!((dev.aether.fabric.ui.AetherModsScreen) mc.currentScreen).probeFavorite(age == 166))
                throw new IllegalStateException("Favorites or settings click failed at tick " + age);
            shot(mc, age == 148 ? "favorites" : "details");
        }
        if (age == 154) {
            ((dev.aether.fabric.ui.AetherModsScreen) mc.currentScreen).probeClick(381, 309);
        }
        if (age == 179) {
            if (!new java.io.File(mc.mcDataDir, "screenshots/details.png").isFile())
                throw new IllegalStateException("Missing menu screenshot");
            System.out.println("[Aether] menu checks passed");
            mc.shutdown();
        }
    }

    private static void shot(Minecraft mc, String name) {
        net.minecraft.util.ScreenShotHelper.saveScreenshot(mc.mcDataDir, name + ".png",
            mc.displayWidth, mc.displayHeight, mc.getFramebuffer());
    }

    private static void spawnCrowd(Minecraft mc) {
        for (int i = 0; i < 96; ++i) {
            double ahead = 7 + i / 12 * 2;
            double side = (i % 12 - 5.5) * 1.35;
            net.minecraft.entity.item.EntityArmorStand stand = new net.minecraft.entity.item.EntityArmorStand(
                mc.theWorld, originX + (side - ahead) / Math.sqrt(2), altitude - i / 12 * 0.7,
                originZ + (side + ahead) / Math.sqrt(2));
            net.minecraft.nbt.NBTTagCompound data = new net.minecraft.nbt.NBTTagCompound();
            stand.writeToNBT(data);
            data.setBoolean("NoGravity", true);
            stand.readFromNBT(data);
            stand.setCurrentItemOrArmor(3, new net.minecraft.item.ItemStack(net.minecraft.init.Items.diamond_chestplate));
            stand.setCurrentItemOrArmor(4, new net.minecraft.item.ItemStack(net.minecraft.init.Items.iron_helmet));
            mc.theWorld.addEntityToWorld(-30000 - i, stand);
        }
    }

    /** Use the same camera angle and tick-based route on every run. */
    private static void holdCamera(Minecraft mc) {
        if (mc.thePlayer == null) {
            return;
        }
        mc.thePlayer.motionX = 0.0;
        mc.thePlayer.motionY = 0.0;
        mc.thePlayer.motionZ = 0.0;
        mc.thePlayer.rotationYaw = 45.0f;
        mc.thePlayer.rotationPitch = 20.0f;
        if (FRAME_TIMING) {
            if (CROWD) mc.thePlayer.rotationPitch = 8.0f;
            double offset = FLIGHT && state == MEASURING ? (ticks - startTick) * 0.6 : 0;
            double y = Math.min(altitude, mc.thePlayer.posY + 0.5);
            mc.thePlayer.setPosition(originX - offset, y, originZ + offset);
        }
        if (!mc.thePlayer.capabilities.isFlying) {
            mc.thePlayer.capabilities.allowFlying = true;
            mc.thePlayer.capabilities.isFlying = true;
        }
    }

    private static void report(Minecraft mc) {
        state = 99;
        if ("1".equals(System.getenv("AETHER_BENCH_SHOT"))) {
            state = WAIT_CAPTURE;
            captureTick = ticks;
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
        if ("1".equals(System.getenv("AETHER_BENCH_CHUNK_BUDGET"))) {
            AbstractModule budget = AbstractModule.getModule("chunk_budget");
            if (budget == null || !budget.isEnabled()) {
                System.err.println("[Aether][bench] chunk budget did not stay enabled");
                System.err.flush();
                Runtime.getRuntime().halt(2);
            }
        }
        double avg = fpsSamples == 0 ? 0.0 : (double) fpsSum / fpsSamples;
        int enabledCount = 0;
        for (AbstractModule module : AbstractModule.modules()) {
            if (module.isEnabled()) enabledCount++;
        }
        if (frames > 0 || FRAME_TIMING) {
            if (CROWD) {
                for (int i = 0; i < 96; i++) {
                    if (mc.theWorld.getEntityByID(-30000 - i) == null)
                        throw new IllegalStateException("Missing crowd model " + i);
                }
            }
            if (frames == 0) throw new IllegalStateException("No frame samples");
            String csvPath = System.getenv("AETHER_BENCH_CSV");
            if (csvPath != null && !csvPath.trim().isEmpty()) {
                try (java.io.PrintWriter out = new java.io.PrintWriter(
                        new java.io.FileWriter(csvPath.trim()))) {
                    out.println("frame_index,frame_ms");
                    for (int i = 0; i < frames; i++) {
                        out.printf(java.util.Locale.ROOT, "%d,%.4f%n", i, intervals[i] / 1e6);
                    }
                } catch (java.io.IOException ioErr) {
                    System.err.println("[Aether][bench] failed writing CSV: " + ioErr.getMessage());
                }
            }
            System.out.println("[Aether][timing] " + new dev.aether.fabric.performance.FrameReport(intervals, frames).summary());
            java.util.Arrays.sort(intervals, 0, frames);
            if (FRAME_TIMING) System.out.printf(java.util.Locale.ROOT,
                "[Aether][flight] fps=%.2f frames=%d p50=%.3f p95=%.3f p99=%.3f ms end=%.1f,%.1f,%.1f%n",
                frames * 1e9 / measuredNs, frames, intervals[frames / 2] / 1e6,
                intervals[frames * 95 / 100] / 1e6, intervals[frames * 99 / 100] / 1e6,
                mc.thePlayer.posX, mc.thePlayer.posY, mc.thePlayer.posZ);
        }
        System.out.println("[Aether][bench] result cfg=" + (cfg == null ? "default" : cfg)
            + " scenario=" + (FLIGHT ? "flight" : CROWD ? "crowd" : PARTICLE_SCENARIO ? "particles" : "static")
            + " avg=" + String.format(java.util.Locale.ROOT, "%.1f", avg)
            + " min=" + (fpsMin == Integer.MAX_VALUE ? 0 : fpsMin)
            + " max=" + fpsMax
            + " samples=" + fpsSamples
            + " enabled=" + enabledCount
            + " preset="+System.getenv("AETHER_VIDEO_PRESET")
            + " scale="+dev.aether.fabric.graphics.VideoProfile.Option.SCALE.get()
            + " vkScale="+System.getProperty("luka.renderScale")
            + " glTarget="+dev.aether.fabric.graphics.WorldScaleRenderer.worldWidth()
            + " clouds="+mc.gameSettings.clouds+" fancy="+mc.gameSettings.fancyGraphics
            + " resolution=" + mc.displayWidth + "x" + mc.displayHeight
            + " chunks=" + mc.theWorld.getChunkProvider().getLoadedChunkCount());
        System.out.flush();
        // The harness runs a disposable world copy. Shut down normally to release Vulkan.
        if (state != WAIT_CAPTURE) mc.shutdown();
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
        if ("1".equals(System.getenv("AETHER_BENCH_CHUNK_BUDGET"))) {
            AbstractModule budget = AbstractModule.getModule("chunk_budget");
            if (budget == null) throw new IllegalStateException("Missing chunk_budget module");
            budget.enable();
            System.out.println("[Aether][bench] profile chunk_budget=" + budget.isEnabled());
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
