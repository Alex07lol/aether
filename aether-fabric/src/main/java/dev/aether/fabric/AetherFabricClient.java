package dev.aether.fabric;

import dev.aether.fabric.graphics.BlurSettings;
import dev.aether.fabric.compat.AetherOneConfigEntrypoint;
import dev.aether.fabric.ui.KeyState;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.*;
import dev.aether.module.impl.movement.*;
import dev.aether.module.impl.performance.*;
import org.lwjgl.input.Keyboard;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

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
        AbstractModule.registerModule(new FreelookModule());
        AbstractModule.registerModule(new SnaplookModule());
        AbstractModule.registerModule(new ZoomModule());
        AbstractModule.registerModule(new BlockOverlayModule());

        // Register performance modules
        AbstractModule.registerModule(new PerformanceModule());
        AbstractModule.registerModule(new FpsOptimizerModule());
        AbstractModule.registerModule(new EntityCullingModule());

        // Register graphics modules
        AbstractModule.registerModule(new FullbrightModule());
        AbstractModule.registerModule(new CustomCrosshairModule());
        AbstractModule.registerModule(new NoHurtCamModule());
        AbstractModule.registerModule(new ParticlesModule());
        AbstractModule.registerModule(new UiBlurModule());
        AbstractModule.registerModule(new AnimationModule());
        AbstractModule.registerModule(new NameTagModule());
        AbstractModule.registerModule(new TimeChangerModule());
        AbstractModule.registerModule(new SkyCustomizationModule());
        CapeModule cape = new CapeModule();
        AbstractModule.registerModule(cape);
        cape.enable();

        dev.aether.fabric.config.FabricModuleConfig.load(Minecraft.getMinecraft().mcDataDir);

        if (glRendering) {
            // Motion blur starts on, matching the module's default; the strength slider drives the level.
            motionBlur.enable();
        }
        syncSettings();
        System.out.println("[Aether] client initialised: renderer="
            + (glRendering ? "OpenGL" : "Vulkan (Astatine)")
            + " motion blur=" + (glRendering ? "enabled" : "off (needs the GL framebuffer)")
            + " level=" + BlurSettings.level + " strength=" + motionBlur.intValue("strength", 50));
    }

    /** Whether the client draws through OpenGL (motion blur's history buffer only works there). */
    public static boolean isGlRendering() {
        return glRendering;
    }

    /** 
     * Per-tick shell input: opens the module list on Right Ctrl, runs every module's own keybind,
     * and then publishes the resulting settings to the renderer.
     */
    public static void onClientTick(Minecraft mc) {
        syncSettings();
        if (mc.currentScreen != null) {
            // Keys belong to the open screen; forget held keys so nothing fires on the way out.
            KeyState.clear();
            return;
        }
        if (KeyState.pressed(MODULE_SCREEN_KEY)) {
            AetherOneConfigEntrypoint.open();
            return;
        }
        for (AbstractModule module : AbstractModule.modules()) {
            int key = module.keybind();
            if (key != Keyboard.KEY_NONE && KeyState.pressed(key)) {
                module.toggle();
            }
        }
    }

    /**
     * Opens the module list; every module also owns its own toggle key. Right Shift belongs to
     * OneConfig also supports its own keybind; Right Ctrl opens Aether's module cards directly.
     */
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
        // Render distance from the performance module; entity culling is applied by RenderManagerMixin.
        dev.aether.module.impl.performance.PerformanceModule.apply(Minecraft.getMinecraft());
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
        BlurSettings.enabled = module.isEnabled() && level > 0;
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
