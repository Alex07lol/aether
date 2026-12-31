package dev.aether.fabric;

import dev.aether.fabric.graphics.BlurSettings;
import dev.aether.fabric.ui.AetherModsScreen;
import dev.aether.fabric.ui.QuickMenu;
import dev.aether.fabric.effect.AetherModuleEffects;
import dev.aether.fabric.ui.KeyState;
import dev.aether.fabric.ui.AetherMainMenuScreen;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.*;
import dev.aether.module.impl.movement.*;
import dev.aether.module.impl.performance.*;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.module.impl.interface_.InterfaceVisibilityModule;
import org.lwjgl.input.Keyboard;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiMainMenu;

/** 
 * Client entry point for Aether on Minecraft 1.8.9 Fabric (Legacy Fabric / Ornithe). 
 * <p>
 * The rendering itself happens in {@link dev.aether.fabric.graphics.BlurRenderer}, driven by the
 * {@link dev.aether.fabric.mixin.EntityRendererMixin} hook; this class only wires the module up and
 * publishes its settings to the renderer.
 */
public final class AetherFabricClient implements ClientModInitializer {

    public static final String MOD_ID = "aether";

    private static MotionBlurModule motionBlur;

    /** False when a Vulkan renderer (Astatine) owns the frame: there is no GL framebuffer to blur. */
    private static boolean glRendering = true;

    @Override
    public void onInitializeClient() {
        dev.aether.fabric.ui.StartupSplash.advance(dev.aether.fabric.ui.StartupSplash.Stage.MODULES);
        // Safe mode (set by the launcher) starts the game with no Aether modules and no saved
        // config touched, so a broken module or layout can be recovered from.
        if (Boolean.getBoolean("aether.safeMode")) {
            System.out.println("[Aether] safe mode requested: modules and config left untouched");
            return;
        }
        glRendering = !FabricLoader.getInstance().isModLoaded("astatine");
        motionBlur = new MotionBlurModule();
        AbstractModule.registerModule(motionBlur);

        // Register movement modules
        AbstractModule.registerModule(new ToggleSprintModule());
        AbstractModule.registerModule(new ToggleSneakModule());
        AbstractModule.registerModule(new SnaplookModule());
        enableDefault(new ZoomModule());
        AbstractModule.registerModule(new FreelookModule());
        AbstractModule.registerModule(new BlockOverlayModule());
        AbstractModule.registerModule(new RawInputModule());

        // Register performance modules (enable safe zero-visual-regression defaults before config load)
        AbstractModule.registerModule(new dev.aether.module.impl.performance.AdaptiveModule());
        enableDefault(new FpsOptimizerModule());
        enableDefault(new EntityCullingModule());
        enableDefault(new ItemModelCacheModule());
        AbstractModule.registerModule(new EntityTickCullModule());
        AbstractModule.registerModule(new ParticleCullModule());
        enableDefault(new ModelMemoryModule());
        enableDefault(new FastCloudsModule());
        enableDefault(new FastWeatherModule());
        AbstractModule.registerModule(new LeafCullingModule());
        enableDefault(new ChunkBudgetModule());
        AbstractModule.registerModule(new TerrainMesherModule());
        enableDefault(new dev.aether.module.impl.performance.FastMathModule());
        AbstractModule.registerModule(new dev.aether.module.impl.performance.FastRenderModule());
        AbstractModule.registerModule(new dev.aether.module.impl.performance.SmoothFpsModule());
        enableDefault(new dev.aether.module.impl.performance.RenderRegionsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.performance.LazyChunkLoadingModule());
        enableDefault(new dev.aether.module.impl.performance.SmartAnimationsModule());
        dev.aether.module.impl.performance.PriorityBoostModule priorityBoost =
            new dev.aether.module.impl.performance.PriorityBoostModule();
        if (dev.aether.fabric.performance.WindowsPriorityBoost.isSupported()) {
            enableDefault(priorityBoost);
            dev.aether.fabric.performance.WindowsPriorityBoost.sync(true);
        } else {
            AbstractModule.registerModule(priorityBoost);
        }
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.DynamicLightsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.BetterGrassModule());
        if (!glRendering) dev.aether.fabric.effect.LeafCulling.registerTerrainHook();

        AbstractModule.registerModule(new dev.aether.module.impl.interface_.ServerProfilesModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.HudGlobalStyle());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.MouseMovementModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.PvpAlertsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.TeamHudModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.TelemetryHudModule(dev.aether.module.impl.hud.TelemetryHudModule.Mode.FPS_GRAPH));
        AbstractModule.registerModule(new dev.aether.module.impl.hud.TelemetryHudModule(dev.aether.module.impl.hud.TelemetryHudModule.Mode.FRAMETIME_GRAPH));
        AbstractModule.registerModule(new dev.aether.module.impl.hud.TelemetryHudModule(dev.aether.module.impl.hud.TelemetryHudModule.Mode.PING_GRAPH));
        AbstractModule.registerModule(new dev.aether.module.impl.hud.TelemetryHudModule(dev.aether.module.impl.hud.TelemetryHudModule.Mode.SESSION_STATS));
        AbstractModule.registerModule(new dev.aether.module.impl.hud.TelemetryHudModule(dev.aether.module.impl.hud.TelemetryHudModule.Mode.SYSTEM_MONITOR));
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.NickHiderModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.NotificationsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.NumericalEnchantsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.AutoReconnectModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.ConfirmDisconnectModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.ScoreboardCustomizerModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.BossBarCustomizerModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.TabListCustomizerModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.ChatCustomizerModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.PaperDollModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.InventoryHudModule());
        AbstractModule.registerModule(new dev.aether.module.impl.hud.HealthDurabilityAlertsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.interface_.AetherStudioModule());
        enableDefault(new dev.aether.module.impl.interface_.DiscordRpcModule());
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.DamageOverlayModule());
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.FPS,
            "hud_fps", "FPS", 1, 2));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.COORDINATES,
            "hud_coordinates", "Coordinates", 1, 5));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.SPEED,
            "hud_speed", "Speed", 1, 8));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.MEMORY,
            "hud_memory", "Memory", 1, 11));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.CLOCK,
            "hud_clock", "Clock", 1, 14));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.DIRECTION,
            "hud_direction", "Direction", 1, 17));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.PING,
            "hud_ping", "Ping", 1, 20));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.SERVER,
            "hud_server", "Server Address", 1, 23));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.KEYSTROKES,
            "hud_keystrokes", "Keystrokes", 100, 100));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.CPS,
            "hud_cps", "CPS Counter", 1, 29));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.POTIONS,
            "hud_potions", "Potion Effects", 1, 32));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.ARMOR,
            "hud_armor", "Armor Status", 1, 35));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.DAY,
            "hud_day", "Day Counter", 1, 38));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.BLOCK,
            "hud_block", "Block Info", 1, 41));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.TARGET,
            "hud_target", "Target Info", 1, 44));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.MOUSE,
            "hud_mouse", "Mouse Display", 1, 47));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.SATURATION,
            "hud_saturation", "Saturation", 1, 50));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.POTION_COUNT,
            "hud_potion_count", "Potion Counter", 1, 53));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.ITEMS,
            "hud_items", "Item Counter", 1, 56));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.STOPWATCH,
            "hud_stopwatch", "Stopwatch", 1, 59));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.TNT,
            "hud_tnt", "TNT Countdown", 1, 62));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.REACH,
            "hud_reach", "Reach Display", 1, 65));
        AbstractModule.registerModule(new HudTextModule(HudTextModule.Kind.COMBO,
            "hud_combo", "Combo Counter", 1, 68));

        AbstractModule.registerModule(InterfaceVisibilityModule.scoreboard());
        AbstractModule.registerModule(InterfaceVisibilityModule.bossbar());

        // Register graphics modules
        AbstractModule.registerModule(new FullbrightModule());
        AbstractModule.registerModule(new CustomCrosshairModule());
        AbstractModule.registerModule(new NoHurtCamModule());
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.AnimationModule());
        AbstractModule.registerModule(new OldAnimationsModule());
        AbstractModule.registerModule(new GlintColorModule());
        AbstractModule.registerModule(new HitEffectsModule());
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.ProjectileTrailModule());
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.SlotHighlightModule());
        AbstractModule.registerModule(new LowFireModule());
        AbstractModule.registerModule(new HitboxModule());
        AbstractModule.registerModule(new ViewModelModule());
        AbstractModule.registerModule(new HitColorModule());
        AbstractModule.registerModule(new ClearWaterModule());
        AbstractModule.registerModule(new ClearGlassModule());
        AbstractModule.registerModule(new ConnectedGlassModule());
        AbstractModule.registerModule(new PackCtmModule());
        AbstractModule.registerModule(new WorldShaderModule());
        AbstractModule.registerModule(new ItemPhysicsModule());
        AbstractModule.registerModule(new SoundTweaksModule());
        AbstractModule.registerModule(new ChunkBordersModule());
        AbstractModule.registerModule(new ItemTweaksModule());
        AbstractModule.registerModule(new NameTagModule());
        AbstractModule.registerModule(new TimeChangerModule());
        enableDefault(new SkyCustomizationModule());
        AbstractModule.registerModule(new dev.aether.module.impl.graphics.PackTextModule());
        AbstractModule.registerModule(new ParticleDetailsModule());
        AbstractModule.registerModule(new ParticleModifierModule());
        AbstractModule.registerModule(new TextureAnimationsModule());
        AbstractModule.registerModule(new TextureQualityModule());
        AbstractModule.registerModule(new EdgeSmoothingModule());
        AbstractModule.registerModule(new UiBlurModule());
        AbstractModule.registerModule(new WavyCapesModule());
        CapeModule cape = new CapeModule();
        AbstractModule.registerModule(cape);
        cape.enable();

        // Motion blur is off on a fresh install; a saved preference still overrides this.
        dev.aether.fabric.font.AetherFontManager.discover(Minecraft.getMinecraft().mcDataDir);
        dev.aether.fabric.studio.autoclip.AutoClipService.instance().init(Minecraft.getMinecraft().mcDataDir);
        dev.aether.fabric.studio.blur.BlurRuntimeManager.instance().probeAsync(Minecraft.getMinecraft().mcDataDir);
        dev.aether.fabric.config.FabricModuleConfig.load(Minecraft.getMinecraft().mcDataDir);
        dev.aether.fabric.graphics.VideoProfile.load(Minecraft.getMinecraft().mcDataDir);
        dev.aether.fabric.graphics.TerrainDetails.register();
        syncSettings();
        System.out.println("[Aether] client initialised: renderer="
            + (glRendering ? "OpenGL" : "Vulkan (Astatine)")
            + " motion blur=" + (motionBlur.isEnabled() ? "enabled" : "off")
            + " level=" + BlurSettings.level + " strength=" + motionBlur.intValue("strength", 50));
    }

    private static void enableDefault(AbstractModule module) {
        AbstractModule.registerModule(module);
        module.enable();
    }

    /** Whether the client draws through OpenGL. */
    public static boolean isGlRendering() {
        return glRendering;
    }

    /** 
     * Per-tick shell input: opens the module list on Right Ctrl, runs every module's own keybind,
     * and then publishes the resulting settings to the renderer.
     */
    public static void onClientTick(Minecraft mc) {
        dev.aether.fabric.cosmetic.SharedCapes.tick(mc);
        dev.aether.fabric.cosmetic.AetherPresence.tick(mc);
        dev.aether.fabric.config.FabricModuleConfig.switchServer(mc != null && mc.theWorld != null
                && mc.getCurrentServerData() != null ? mc.getCurrentServerData().serverIP : null);
        dev.aether.fabric.config.FabricModuleConfig.tick();
        dev.aether.fabric.graphics.TerrainDetails.tick(mc);
        syncSettings();
        if (Boolean.getBoolean("aether.verifySetup")) dev.aether.fabric.ui.VideoProbe.tick(mc);
        if (!Boolean.getBoolean("aether.safeMode") && mc.currentScreen instanceof AetherMainMenuScreen && !dev.aether.fabric.graphics.VideoProfile.configured
                && System.getenv("AETHER_BENCH")==null && System.getenv("AETHER_PROBE")==null) {
            mc.displayGuiScreen(new dev.aether.fabric.ui.VideoSetup(mc.currentScreen,true));
            return;
        }
        // Recover Aether's title screen after a vanilla screen transition.
        if (mc.currentScreen instanceof GuiMainMenu) {
            mc.displayGuiScreen(new AetherMainMenuScreen());
            return;
        }
        if (mc.currentScreen != null) {
            // Keys belong to the open screen; forget held keys so nothing fires on the way out.
            KeyState.clear();
            AetherModuleEffects.tick(mc, false);
            return;
        }
        KeyState.beginTick();
        if (KeyState.pressed(Keyboard.KEY_RSHIFT) && mc.thePlayer != null) {
            mc.displayGuiScreen(new QuickMenu());
            AetherModuleEffects.tick(mc, false);
            return;
        }
        if (KeyState.pressed(MODULE_SCREEN_KEY)) {
            mc.displayGuiScreen(new AetherModsScreen(null));
            AetherModuleEffects.tick(mc, false);
            return;
        }
        for (AbstractModule module : AbstractModule.modules()) {
            int key = module.keybind();
            if (key != Keyboard.KEY_NONE && KeyState.pressed(key)) {
                String id = module.metadata().id();
                // Freelook, Snaplook, and Zoom use their key as a hold key while enabled in the GUI.
                if ("freelook".equals(id) || "snaplook".equals(id) || "zoom".equals(id)) {
                    continue;
                }
                module.toggle();
            }
        }
        AetherModuleEffects.tick(mc, true);
    }

    /** Right Ctrl opens Aether's module cards. */
    public static final int MODULE_SCREEN_KEY = Keyboard.KEY_RCONTROL;

    // Diagnostic: AETHER_FPS_LOG=1 prints the frame rate once a second (renderer comparisons).
    private static final boolean FPS_LOG = System.getenv("AETHER_FPS_LOG") != null;
    private static int fpsTicks;

    /** Called once per client tick from {@code MinecraftMixin}. */
    public static void syncSettings() {
        if (FPS_LOG && ++fpsTicks % 20 == 0) {
            System.out.println("[Aether][fps] " + Minecraft.getDebugFPS());
        }
        dev.aether.fabric.debug.UiProbe.tick();
        AbstractModule fpsOpt = AbstractModule.getModule(FpsOptimizerModule.ID);
        dev.aether.fabric.performance.PerfDiagnostics.setEnabled(
            fpsOpt != null && fpsOpt.isEnabled() && fpsOpt.boolValue("perfDiagnostics", false));
        // Entity culling is applied by RenderManagerMixin.
        MotionBlurModule module = motionBlur;
        if (module == null) {
            return;
        }
        int strength = module.intValue("strength", 50);
        // 0-100 strength maps onto the renderer's 1-10 levels; 0 turns the pass off entirely.
        int level = AlphaMathLevel.of(strength);
        BlurSettings.level = level;
        BlurSettings.mode = BlurSettings.MODE_CAPPED;
        BlurSettings.referenceFps = 240;
        boolean enabled = module.isEnabled() && level > 0;
        if (!enabled && BlurSettings.enabled) dev.aether.fabric.graphics.BlurRenderer.reset();
        BlurSettings.enabled = enabled;
    }

    private static final class AlphaMathLevel {
        private AlphaMathLevel() {}

        static int of(int strength) {
            if (strength <= 0) {
                return 0;
            }
            return Math.max(1, Math.min(10, strength / 10));
        }
    }
}
