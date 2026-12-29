package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.fabric.graphics.VideoProfile;
import dev.aether.fabric.graphics.VideoProfile.Option;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import dev.aether.fabric.graphics.AtlasAnisotropy;
import dev.aether.fabric.graphics.EdgeSmoothingRenderer;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.BetterGrassModule;
import dev.aether.module.impl.graphics.CapeModule;
import dev.aether.module.impl.graphics.ClearGlassModule;
import dev.aether.module.impl.graphics.ClearWaterModule;
import dev.aether.module.impl.graphics.DynamicLightsModule;
import dev.aether.module.impl.graphics.EdgeSmoothingModule;
import dev.aether.module.impl.graphics.ParticleDetailsModule;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.graphics.TextureAnimationsModule;
import dev.aether.module.impl.graphics.TextureQualityModule;
import dev.aether.module.impl.graphics.TimeChangerModule;
import dev.aether.module.impl.movement.ZoomModule;
import dev.aether.module.impl.performance.ChunkBudgetModule;
import dev.aether.module.impl.performance.EntityCullingModule;
import dev.aether.module.impl.performance.EntityTickCullModule;
import dev.aether.module.impl.performance.FastCloudsModule;
import dev.aether.module.impl.performance.FastMathModule;
import dev.aether.module.impl.performance.FastRenderModule;
import dev.aether.module.impl.performance.FastWeatherModule;
import dev.aether.module.impl.performance.FpsOptimizerModule;
import dev.aether.module.impl.performance.ItemModelCacheModule;
import dev.aether.module.impl.performance.LazyChunkLoadingModule;
import dev.aether.module.impl.performance.LeafCullingModule;
import dev.aether.module.impl.performance.ModelMemoryModule;
import dev.aether.module.impl.performance.ParticleCullModule;
import dev.aether.module.impl.performance.PriorityBoostModule;
import dev.aether.module.impl.performance.RenderRegionsModule;
import dev.aether.module.impl.performance.SmartAnimationsModule;
import dev.aether.module.impl.performance.SmoothFpsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.settings.GameSettings;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * OptiFine/Luka-structured Video Settings screen: Main page with core settings + 5 sub-pages
 * (Quality, Details, Performance, Animations, Other), sliders, scrolling, and 500ms hover tooltips.
 */
public final class GuiAetherVideoSettings extends GuiScreen {

    private static final String[][] PAGES = {
        { "Quality", "Quality Settings" },
        { "Details", "Detail Settings" },
        { "Performance", "Performance Settings" },
        { "Animations", "Animation Settings" },
        { "Other", "Other Settings" },
    };

    private DisplayMode selectedMode, previousMode;
    private long confirmUntil;
    private String resolutionError;
    private static final int DONE = 200;
    private static final int ALL_ON = 202;
    private static final int ALL_OFF = 203;
    private static final int OPTIMAL_PRESET = 204;
    private static final int PAGE_BASE = 300;
    private static final int CELL_BASE = 1000;

    private static final int LEFT = 155;
    private static final int COLUMN = 160;
    private static final int BUTTON_W = 150;
    private static final int ROW_H = 21;
    private static final int HOVER_MS = 500;

    private final GuiScreen parent;
    private final List<GuiButton> cells = new ArrayList<GuiButton>();
    private String page; // null = Main
    private int scroll;
    private Runnable pending;
    private GuiButton hovered;
    private long hoverStart;
    private boolean armAllOff;
    private GuiButton allOffBtn;

    public GuiAetherVideoSettings(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        cells.clear();
        armAllOff = false;
        allOffBtn = null;

        if (page == null) {
            buildMainPage();
            for (int i = 0; i < PAGES.length; i++) {
                cells.add(new TipButton(PAGE_BASE + i, PAGES[i][0] + "...",
                    "Open " + PAGES[i][1].toLowerCase() + ".", null));
            }
            addToggle("Resolution", () -> mc.displayWidth+" x "+mc.displayHeight, () -> pending=() -> {
                page="Display"; scroll=0; initGui();
            }, "Choose an available display size and test it for 15 seconds.");
        } else if ("Display".equals(page)) {
            buildDisplayPage();
        } else if ("Quality".equals(page)) {
            buildQualityPage();
        } else if ("Details".equals(page)) {
            buildDetailsPage();
        } else if ("Performance".equals(page)) {
            buildPerformancePage();
        } else if ("Animations".equals(page)) {
            buildAnimationsPage();
        } else if ("Other".equals(page)) {
            buildOtherPage();
        }

        for (GuiButton c : cells) {
            if (c != null) buttonList.add(c);
        }

        int footer = footerY();
        if ("Animations".equals(page)) {
            TipButton onBtn = new TipButton(ALL_ON, BUTTON_W, "All ON", "Enable all texture animations and particles.", null);
            onBtn.xPosition = width / 2 - LEFT;
            onBtn.yPosition = footer;
            buttonList.add(onBtn);
            allOffBtn = new TipButton(ALL_OFF, BUTTON_W, "All OFF", "Disable all texture animations and particles (click twice).", null);
            allOffBtn.xPosition = width / 2 - LEFT + COLUMN;
            allOffBtn.yPosition = footer;
            buttonList.add(allOffBtn);
        } else if ("Other".equals(page)) {
            GuiButton opt = new TipButton(OPTIMAL_PRESET, 200, "Graphics Presets...",
                "Select a graphics preset and preview HUD modules.", null);
            opt.xPosition = width / 2 - 100;
            opt.yPosition = footer;
            buttonList.add(opt);
        }

        GuiButton done = new GuiButton(DONE, width / 2 - 100, doneY(), 200, 20, I18n.format("gui.done"));
        buttonList.add(done);
        layout();
    }

    private void buildMainPage() {
        final GameSettings g = mc.gameSettings;
        addToggle("Graphics", () -> g.fancyGraphics ? "Fancy" : "Fast",
            () -> { g.fancyGraphics = !g.fancyGraphics; if (mc.theWorld!=null) mc.renderGlobal.loadRenderers(); g.saveOptions(); },
            "Default tree, weather and vignette quality. Individual overrides take priority.");
        addSlider("Render Distance", 2, 32, 1, () -> (float) g.renderDistanceChunks,
            v -> { g.renderDistanceChunks = Math.round(v); mc.renderGlobal.setDisplayListEntitiesDirty(); g.saveOptions(); },
            v -> Math.round(v) + " chunks",
            "How many chunks are visible. Lowering this gives the largest FPS boost.");
        addToggle("Smooth Lighting", () -> aoLabel(g.ambientOcclusion),
            () -> { g.ambientOcclusion = (g.ambientOcclusion + 1) % 3; if (mc.theWorld!=null) mc.renderGlobal.loadRenderers(); g.saveOptions(); },
            "Soft shadows in block corners. Off is fastest; Maximum is smoothest.");
        addSlider("Max Framerate", 10, 260, 10, () -> (float) Math.min(260, Math.max(10, g.limitFramerate)),
            v -> { g.limitFramerate = Math.round(v); g.saveOptions(); },
            v -> Math.round(v) >= 260 ? "Unlimited" : (Math.round(v) + " FPS"),
            "Frame rate cap. All the way right is Unlimited.");
        addToggle("GUI Scale", () -> guiScaleLabel(g.guiScale),
            () -> {
                g.guiScale = (g.guiScale + 1) % 4;
                g.saveOptions();
                net.minecraft.client.gui.ScaledResolution sr = new net.minecraft.client.gui.ScaledResolution(mc);
                setWorldAndResolution(mc, sr.getScaledWidth(), sr.getScaledHeight());
            },
            "Interface size: Auto, Small, Normal, or Large.");
        addSlider("Brightness", 0, 100, 5, () -> (float) Math.round(g.gammaSetting * 100F),
            v -> { g.gammaSetting = v / 100F; g.saveOptions(); },
            v -> Math.round(v) == 0 ? "Moody" : (Math.round(v) >= 100 ? "Bright" : ("+" + Math.round(v) + "%")),
            "Vanilla gamma brightness.");
        addToggle("View Bobbing", () -> boolStr(g.viewBobbing),
            () -> { g.viewBobbing = !g.viewBobbing; g.saveOptions(); },
            "Camera bobs while walking.");
        addToggle("Use VBOs", () -> boolStr(g.useVbo),
            () -> { g.useVbo = !g.useVbo; mc.renderGlobal.loadRenderers(); g.saveOptions(); },
            "Vertex Buffer Objects: usually faster on modern GPUs.");
        addToggle("Clouds", () -> cloudsLabel(g.clouds),
            () -> {
                g.clouds = (g.clouds + 1) % 3;
                if (g.clouds==2) VideoProfile.cloudWalls();
                g.saveOptions();
            },
            "Flat or 3D clouds. Hidden below 4 chunks and by some shader packs.");
        addToggle("Dynamic FOV", () -> {
                AbstractModule m = AbstractModule.getModule(ZoomModule.ID);
                return boolStr(m == null || m.boolValue("dynamicFov", true));
            },
            () -> {
                AbstractModule m = AbstractModule.getModule(ZoomModule.ID);
                if (m != null) m.setBoolValue("dynamicFov", !m.boolValue("dynamicFov", true));
            },
            "Sprinting, speed effects, and bows widen or narrow FOV.");
        addToggle("VSync", () -> boolStr(g.enableVsync),
            () -> { g.enableVsync = !g.enableVsync; org.lwjgl.opengl.Display.setVSyncEnabled(g.enableVsync); g.saveOptions(); },
            "Matches monitor refresh rate. Prevents tearing but adds input latency.");
        addChoice(DynamicLightsModule.ID, "mode", "Dynamic Lights",
            new String[] { "Off", "Fast", "Fancy" },
            "Held torches, glowstone, and burning entities emit client-side light.");
        addSlider("World Resolution",25,100,5,()->(float)Option.SCALE.get(),v->Option.SCALE.set(Math.round(v)),
            v->Math.round(v)+"%","Scales the 3D world only. Shader packs can require native resolution.");
        detail(Option.TREES,"Trees",true,"Fast uses opaque leaves. Smart removes hidden faces. Fancy keeps transparent layers.",
            "Default","Fast","Smart","Fancy");
        addToggle("Alternate Blocks", () -> boolStr(g.allowBlockAlternatives),
            () -> { g.allowBlockAlternatives = !g.allowBlockAlternatives; mc.renderGlobal.loadRenderers(); g.saveOptions(); },
            "Randomly rotated block variants from resource packs.");
        addToggle("Presets", () -> "Choose...", () -> pending=() -> mc.displayGuiScreen(new VideoSetup(this, false)),
            "Maximum FPS, Competitive, Balanced or Quality.");
    }

    private void buildQualityPage() {
        final GameSettings g = mc.gameSettings;
        addSlider("Mipmap Levels", 0, 4, 1, () -> (float) g.mipmapLevels,
            v -> { g.mipmapLevels = Math.round(v); g.saveOptions(); mc.refreshResources(); },
            v -> Math.round(v) == 0 ? "OFF" : String.valueOf(Math.round(v)),
            "Smooths distant textures. 0 is sharpest and fastest.");
        AbstractModule quality = AbstractModule.getModule(TextureQualityModule.ID);
        TipButton aniso = new TipButton(CELL_BASE + cells.size(), "",
            "Keeps ground textures sharp at shallow angles. Requires Mipmap Levels > 0.", () -> {
            if (quality == null || !AtlasAnisotropy.isSupported()) return;
            int max = Math.min(16, Math.max(1, AtlasAnisotropy.maxSupported()));
            int cur = quality.isEnabled() ? quality.intValue("anisotropy", 1) : 1;
            int next = cur >= max ? 1 : Math.min(max, Math.max(2, cur * 2));
            quality.setNumberValue("anisotropy", next);
            if (next > 1 && !quality.isEnabled()) quality.enable();
            else if (next <= 1 && quality.isEnabled()) quality.disable();
            FabricModuleConfig.changed();
            AtlasAnisotropy.applyCurrent();
        });
        aniso.enabled = AtlasAnisotropy.isSupported();
        aniso.labelFn = () -> {
            if (!AtlasAnisotropy.isSupported() || quality == null) return "Anisotropic Filtering: N/A";
            int eff = quality.isEnabled() ? Math.min(quality.intValue("anisotropy", 1), AtlasAnisotropy.maxSupported()) : 1;
            return "Anisotropic Filtering: " + (eff <= 1 ? "OFF" : (eff + "x"));
        };
        aniso.displayString = aniso.labelFn.get();
        cells.add(aniso);

        AbstractModule edge=AbstractModule.getModule(EdgeSmoothingModule.ID);
        boolean supported=edge!=null && EdgeSmoothingRenderer.isSupported();
        addToggle("Anti-Aliasing",()->!supported ? "N/A" : !edge.isEnabled() ? "Off" : Option.AA.get()==1 ? "FXAA" : "Light",()->{
            if (!edge.isEnabled()) { Option.AA.set(0); edge.enable(); }
            else if (Option.AA.get()==0) Option.AA.set(1);
            else edge.disable();
            VideoProfile.save();
            FabricModuleConfig.changed();
        },"Light smooths local edges. FXAA follows the edge direction with additional samples.");
        cells.get(cells.size()-1).enabled=supported;

        addModuleToggle(ClearWaterModule.ID, "Clear Water",
            "Makes underwater visibility clearer.");
        addModuleToggle(ClearGlassModule.ID, "Clear Glass",
            "Removes interior glass border pixels for cleaner visibility.");
        addChoice(BetterGrassModule.ID, "mode", "Better Grass",
            new String[] { "Off", "Fast", "Fancy" },
            "Extends top grass texture onto grass block sides.");
        addModuleSetting(SkyCustomizationModule.ID, "packSky", "Custom Sky",
            "Enables OptiFine and MCPatcher custom sky layers from resource packs.");
    }

    private void buildDetailsPage() {
        final GameSettings g = mc.gameSettings;
        detail(Option.WEATHER,"Rain & Snow",false,"Default follows Graphics and Custom Sky.","Default","Off","Fast","Fancy");
        detail(Option.WATER,"Water",true,"Fast samples a single biome tint for each water block.","Fancy","Fast");
        detail(Option.ITEMS,"Dropped Items",false,"Fast draws one copy of a dropped stack.","Fancy","Fast");
        detail(Option.TRANSLUCENT,"Translucent Blocks",false,"Fast skips re-sorting transparent faces as you move.","Fancy","Fast");
        detail(Option.FOG,"Fog",false,"Default follows Custom Sky. Fast pushes fog toward the edge.","Off","Fast","Fancy","Default");
        detail(Option.VIGNETTE,"Vignette",false,"Fast uses a fixed light vignette.","Default","Off","Fast","Fancy");
        addToggle("Particles",()->new String[]{"All","Decreased","Minimal"}[g.particleSetting],
            ()->{g.particleSetting=(g.particleSetting+1)%3;g.saveOptions();},"Controls vanilla particle density.");
        addSlider("Entity Distance",25,500,5,()->(float)Option.DISTANCE.get(),v->Option.DISTANCE.set(Math.round(v)),
            v->Math.round(v)+"%","Scales entity visibility within the server tracking distance.");
        addSlider("Cloud Height",-64,128,4,()->(float)Option.HEIGHT.get(),v->Option.HEIGHT.set(Math.round(v)),
            v->Math.round(v)+" blocks","Vertical offset from the dimension cloud layer.");
        detail(Option.BLEND,"Biome Blend",true,"Larger areas smooth biome colors but cost chunk build time.","Off","3x3","5x5","7x7");
        addModuleToggle(SkyCustomizationModule.ID, "Sky",
            "Renders sky dome and horizon colors.");
        addModuleSetting(SkyCustomizationModule.ID, "stars", "Stars",
            "Renders night-time stars.");
        addModuleSetting(SkyCustomizationModule.ID, "sun", "Sun",
            "Renders the sun.");
        addModuleSetting(SkyCustomizationModule.ID, "moon", "Moon",
            "Renders the moon.");
        addToggle("Held Item Tooltips", () -> boolStr(g.heldItemTooltips),
            () -> { g.heldItemTooltips = !g.heldItemTooltips; g.saveOptions(); },
            "Shows the held item name above the hotbar when switching slots.");
        addToggle("Entity Shadows", () -> boolStr(g.entityShadows),
            () -> { g.entityShadows = !g.entityShadows; g.saveOptions(); },
            "Draws circular shadows under players, mobs, and items.");
        addModuleToggle(CapeModule.ID, "Show Capes",
            "Displays player capes.");
    }

    private void buildPerformancePage() {
        addModuleToggle(FpsOptimizerModule.ID, "FPS Optimizer",
            "Master Aether FPS optimization controller.");
        addModuleToggle(FastRenderModule.ID, "Fast Render",
            "Optimizes OpenGL render state hints and reduces redundant state flushes.");
        addModuleToggle(FastMathModule.ID, "Fast Math",
            "Uses a fast trigonometric lookup table in MathHelper.");
        addModuleToggle(SmoothFpsModule.ID, "Smooth FPS",
            "Flushes GPU queue at frame end to stabilize frame-time pacing.");
        addModuleToggle(RenderRegionsModule.ID, "Render Regions",
            "Batches chunk region rendering to reduce CPU draw-call overhead.");
        addModuleToggle(LazyChunkLoadingModule.ID, "Lazy Chunk Loading",
            "Spreads distant chunk uploads across frames without delaying nearby block edits.");
        addModuleToggle(ChunkBudgetModule.ID, "Chunk Budget",
            "Caps per-frame chunk rebuild time to smooth 1% low frame times.");
        addModuleToggle(SmartAnimationsModule.ID, "Smart Animations",
            "Skips animated sprite uploads for textures not observed in active renders.");
        addModuleToggle(EntityCullingModule.ID, "Entity Culling",
            "Skips rendering entities occluded behind solid terrain.");
        addModuleToggle(EntityTickCullModule.ID, "Entity Tick Cull",
            "Throttles distant background entity ticks.");
        addModuleToggle(ParticleCullModule.ID, "Particle Cull",
            "Caps and culls off-screen or distant particles.");
        addModuleToggle(ItemModelCacheModule.ID, "Item Model Cache",
            "Caches baked item models to reduce per-frame allocations.");
        addModuleToggle(ModelMemoryModule.ID, "Model Memory",
            "Trims unused baked model memory.");
        addModuleSetting(EntityCullingModule.ID, "frustumCulling", "View Cone Culling",
            "Culls entities outside the camera view frustum.");
        addModuleToggle(FastCloudsModule.ID, "Fast Clouds",
            "Batches cloud geometry into a single draw call per pass.");
        addModuleToggle(FastWeatherModule.ID, "Fast Weather",
            "Uses lighter rain and snow rendering.");
        addModuleSetting(FpsOptimizerModule.ID, "unfocusedFpsCap", "Unfocused FPS Cap",
            "Caps FPS while the game window is in the background.");
        TipButton prio = addModuleToggle(PriorityBoostModule.ID, "Priority Boost",
            "Raises Windows process and thread priority to Above Normal to reduce background stutter.");
        if (prio != null && !dev.aether.fabric.performance.WindowsPriorityBoost.isSupported()) {
            prio.enabled = false;
        }
    }

    private void buildAnimationsPage() {
        addModuleToggle(TextureAnimationsModule.ID, "Texture Animations",
            "Master switch for animated block/item textures.");
        addModuleSetting(TextureAnimationsModule.ID, "water", "Water Animated", "Animates water textures.");
        addModuleSetting(TextureAnimationsModule.ID, "lava", "Lava Animated", "Animates lava textures.");
        addModuleSetting(TextureAnimationsModule.ID, "fire", "Fire Animated", "Animates fire textures.");
        addModuleSetting(TextureAnimationsModule.ID, "portal", "Portal Animated", "Animates nether portal textures.");
        addModuleSetting(TextureAnimationsModule.ID, "other", "Other Sprites", "Animates other block and item sprites.");
        AbstractModule anims = AbstractModule.getModule(TextureAnimationsModule.ID);
        if (anims != null) {
            TipButton rateBtn = new TipButton(CELL_BASE + cells.size(), "",
                "Controls animated texture update rate (20Hz, 10Hz, or 5Hz).", () -> {
                int cur = anims.intValue("tickInterval", 1);
                int next = cur <= 1 ? 2 : (cur == 2 ? 4 : 1);
                anims.setNumberValue("tickInterval", next);
                FabricModuleConfig.changed();
            });
            rateBtn.labelFn = () -> {
                int rate = anims.intValue("tickInterval", 1);
                return "Anim Rate: " + (rate <= 1 ? "20Hz (1x)" : ((20 / rate) + "Hz (" + rate + "x)"));
            };
            rateBtn.displayString = rateBtn.labelFn.get();
            cells.add(rateBtn);
        }
        addModuleToggle(ParticleDetailsModule.ID, "Particle Details",
            "Master switch for Aether particle filters.");
        String[] pNames = { "Smoke", "Flame", "Portal", "Redstone", "Explosions", "Fireworks", "Rain Splashes" };
        String[] pKeys = { "smoke", "flame", "portal", "redstone", "explosions", "fireworks", "rain" };
        for (int i = 0; i < pKeys.length; i++) {
            addModuleSetting(ParticleDetailsModule.ID, pKeys[i], pNames[i],
                "Toggle " + pNames[i].toLowerCase() + " particles.");
        }
        addModuleToggle(dev.aether.module.impl.graphics.ParticleModifierModule.ID, "Particle Modifier",
            "Master switch for combat hit particle modifications.");
        addModuleSetting(dev.aether.module.impl.graphics.ParticleModifierModule.ID, "showCriticals", "Show Criticals",
            "Toggle critical hit particles.");
        addModuleSetting(dev.aether.module.impl.graphics.ParticleModifierModule.ID, "showSharpness", "Show Sharpness",
            "Toggle sharpness hit particles.");
        addModuleSetting(dev.aether.module.impl.graphics.ParticleModifierModule.ID, "alwaysSharpness", "Always Sharpness",
            "Emit blue sharpness stars on every hit even without a Sharpness weapon.");
        addModuleSetting(dev.aether.module.impl.graphics.ParticleModifierModule.ID, "alwaysCriticals", "Always Criticals",
            "Emit critical hit stars on every melee hit.");
        AbstractModule parts = AbstractModule.getModule(dev.aether.module.impl.graphics.ParticleModifierModule.ID);
        if (parts != null) {
            addSlider("Crit Multiplier", 1, 10, 1, () -> (float) parts.intValue("critMultiplier", 1),
                v -> { parts.setNumberValue("critMultiplier", Math.round(v)); FabricModuleConfig.changed(); },
                v -> Math.round(v) + "x",
                "Multiplies critical hit particle bursts (1x-10x).");
            addSlider("Sharpness Mult", 1, 10, 1, () -> (float) parts.intValue("sharpnessMultiplier", 1),
                v -> { parts.setNumberValue("sharpnessMultiplier", Math.round(v)); FabricModuleConfig.changed(); },
                v -> Math.round(v) + "x",
                "Multiplies sharpness hit particle bursts (1x-10x).");
        }
    }

    private void buildOtherPage() {
        final GameSettings g = mc.gameSettings;
        addToggle("Fullscreen", () -> boolStr(mc.isFullScreen()),
            () -> { mc.toggleFullscreen(); g.saveOptions(); },
            "Toggle exclusive fullscreen mode (F11).");
        addToggle("3D Anaglyph", () -> boolStr(g.anaglyph),
            () -> { g.anaglyph = !g.anaglyph; mc.refreshResources(); g.saveOptions(); },
            "Red/cyan stereoscopic 3D mode.");
        addToggle("Advanced Tooltips", () -> boolStr(g.advancedItemTooltips),
            () -> { g.advancedItemTooltips = !g.advancedItemTooltips; g.saveOptions(); },
            "Shows item IDs and durability in tooltips (F3+H).");
        addModuleToggle(TimeChangerModule.ID, "Time Changer",
            "Overrides client-side world time of day.");
        addModuleSetting(FpsOptimizerModule.ID, "perfDiagnostics", "Perf Diagnostics",
            "Shows live frame-time, 1% low, and chunk-update HUD diagnostics.");
    }

    private void detail(Option o,String name,boolean terrain,String tip,String... labels) {
        addToggle(name,()->labels[o.get()],()->{
            o.set((o.get()+1)%labels.length);
            VideoProfile.save();
            if (terrain && mc.theWorld!=null) mc.renderGlobal.loadRenderers();
        },tip);
    }

    private void buildDisplayPage() {
        if (previousMode!=null) {
            addToggle("Keep",()->VideoModes.size(selectedMode),()->pending=()->{
                mc.gameSettings.overrideWidth=selectedMode.getWidth();
                mc.gameSettings.overrideHeight=selectedMode.getHeight();
                mc.gameSettings.saveOptions();
                previousMode=null;
                initGui();
            },"Save this resolution.");
            addToggle("Revert",()->VideoModes.size(previousMode),()->pending=this::revertMode,"Return to the last display size.");
            return;
        }
        addToggle("Fullscreen",()->boolStr(mc.isFullScreen()),()->pending=()->{
            mc.toggleFullscreen(); mc.gameSettings.saveOptions(); initGui();
        },"Switch between fullscreen and windowed.");
        addToggle("Window",()->"Launcher size",()->{
            mc.gameSettings.overrideWidth=mc.gameSettings.overrideHeight=0;
            mc.gameSettings.saveOptions();
        },"Use the launcher size and desktop fullscreen mode on next start.");
        for (DisplayMode mode:VideoModes.available()) {
            addToggle(VideoModes.size(mode),()->mc.isFullScreen()?mode.getFrequency()+" Hz":"Window",()->pending=()->{
                previousMode=Display.getDisplayMode();
                selectedMode=mode;
                confirmUntil=System.currentTimeMillis()+15000;
                resolutionError=null;
                scroll=0;
                try { VideoModes.apply(mc,mode); } catch (Exception e) { revertMode(); resolutionError="Mode unavailable"; }
                initGui();
            },"Test for 15 seconds. Escape reverts.");
        }
    }

    private void revertMode() {
        DisplayMode restore=previousMode;
        previousMode=null;
        try { VideoModes.apply(mc,restore); }
        catch (Exception e) { resolutionError="Restore failed - use F11"; }
        initGui();
    }

    @Override public void updateScreen() {
        if (previousMode!=null && System.currentTimeMillis()>=confirmUntil) revertMode();
    }

    @Override public void onGuiClosed() {
        VideoProfile.save();
        if (previousMode!=null) revertMode();
    }

    void verifyClick(String prefix) {
        for (GuiButton cell:cells) if (cell!=null && cell.displayString.startsWith(prefix)) {
            if (cell instanceof SliderButton) ((SliderButton)cell).updateFromMouse(cell.xPosition+4);
            else actionPerformed(cell);
            return;
        }
        throw new AssertionError("No control: "+prefix);
    }

    private void addToggle(String name, java.util.function.Supplier<String> valFn, Runnable onClick, String tip) {
        TipButton b = new TipButton(CELL_BASE + cells.size(), "", tip, onClick);
        b.labelFn = () -> name + ": " + valFn.get();
        b.displayString = b.labelFn.get();
        cells.add(b);
    }

    private TipButton addModuleToggle(String id, String name, String tip) {
        AbstractModule mod = AbstractModule.getModule(id);
        if (mod == null) return null;
        TipButton b = new TipButton(CELL_BASE + cells.size(), "", tip, () -> {
            mod.toggle();
            FabricModuleConfig.changed();
        });
        b.labelFn = () -> name + ": " + (mod.isEnabled() ? "ON" : "OFF");
        b.displayString = b.labelFn.get();
        cells.add(b);
        return b;
    }

    private void addModuleSetting(String id, String key, String name, String tip) {
        AbstractModule mod = AbstractModule.getModule(id);
        if (mod == null) return;
        TipButton b = new TipButton(CELL_BASE + cells.size(), "", tip, () -> {
            mod.setBoolValue(key, !mod.boolValue(key, true));
            FabricModuleConfig.changed();
        });
        b.labelFn = () -> name + ": " + (mod.boolValue(key, true) ? "ON" : "OFF");
        b.displayString = b.labelFn.get();
        cells.add(b);
    }

    private void addChoice(String id, String key, String name, String[] choices, String tip) {
        AbstractModule mod = AbstractModule.getModule(id);
        if (mod == null) return;
        TipButton b = new TipButton(CELL_BASE + cells.size(), "", tip, () -> {
            String cur = mod.isEnabled() ? mod.stringValue(key, choices[0]) : choices[0];
            int idx = Arrays.asList(choices).indexOf(cur);
            String next = choices[(idx + 1) % choices.length];
            mod.setStringValue(key, next);
            if ("Off".equalsIgnoreCase(next)) mod.disable();
            else mod.enable();
            FabricModuleConfig.changed();
        });
        b.labelFn = () -> {
            String val = mod.isEnabled() ? mod.stringValue(key, choices[0]) : choices[0];
            return name + ": " + val;
        };
        b.displayString = b.labelFn.get();
        cells.add(b);
    }

    private void addSlider(String name, float min, float max, float step,
                           java.util.function.Supplier<Float> getter,
                           java.util.function.Consumer<Float> setter,
                           java.util.function.Function<Float, String> fmt,
                           String tip) {
        cells.add(new SliderButton(CELL_BASE + cells.size(), name, min, max, step, getter, setter, fmt, tip));
    }

    private int top() { return Math.max(height / 6 - 12, 27); }
    private int doneY() { return Math.min(height / 6 + 179, height - 25); }
    private int footerY() { return doneY() - 24; }
    private int visibleRows() {
        int bottom = ("Animations".equals(page) || "Other".equals(page)) ? footerY() : doneY();
        return Math.max(1, (bottom - top() + 1) / ROW_H);
    }
    private int maxScroll() { return Math.max(0, (cells.size() + 1) / 2 - visibleRows()); }

    private void layout() {
        scroll = Math.max(0, Math.min(scroll, maxScroll()));
        for (int i = 0; i < cells.size(); i++) {
            GuiButton cell = cells.get(i);
            if (cell == null) continue;
            int row = i / 2 - scroll;
            cell.visible = row >= 0 && row < visibleRows();
            cell.xPosition = width / 2 - LEFT + (i % 2) * COLUMN;
            cell.yPosition = top() + row * ROW_H;
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (!button.enabled || button instanceof SliderButton) return;
        if (button.id == DONE) {
            pending = this::back;
            return;
        }
        if (button.id >= PAGE_BASE && button.id < PAGE_BASE + PAGES.length) {
            final int idx = button.id - PAGE_BASE;
            pending = () -> {
                page = PAGES[idx][0];
                scroll = 0;
                initGui();
            };
            return;
        }
        if (button.id == ALL_ON || button.id == ALL_OFF) {
            final boolean on = button.id == ALL_ON;
            if (!on && !armAllOff) {
                armAllOff = true;
                if (allOffBtn != null) allOffBtn.displayString = "Click again to turn all OFF";
                return;
            }
            pending = () -> {
                setAllAnimations(on);
                initGui();
            };
            return;
        }
        if (button.id == OPTIMAL_PRESET) {
            pending = () -> mc.displayGuiScreen(new VideoSetup(this,false));
            return;
        }
        if (button instanceof TipButton) {
            final TipButton tb = (TipButton) button;
            if (tb.onClick != null) tb.onClick.run();
            if (tb.labelFn != null) tb.displayString = tb.labelFn.get();
        }
    }

    private void setAllAnimations(boolean on) {
        AbstractModule anims = AbstractModule.getModule(TextureAnimationsModule.ID);
        if (anims != null) {
            if (on) anims.enable(); else anims.disable();
            for (String k : new String[] { "water", "lava", "fire", "portal", "other" }) {
                anims.setBoolValue(k, on);
            }
        }
        AbstractModule parts = AbstractModule.getModule(ParticleDetailsModule.ID);
        if (parts != null) {
            if (on) parts.enable(); else parts.disable();
            for (String k : new String[] { "smoke", "flame", "portal", "redstone", "explosions", "fireworks", "rain" }) {
                parts.setBoolValue(k, on);
            }
        }
        FabricModuleConfig.changed();
    }

    @Override
    public void handleMouseInput() {
        try {
            super.handleMouseInput();
        } catch (Exception ignored) {
        }
        int wheel = Mouse.getEventDWheel();
        if (wheel != 0 && maxScroll() > 0) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll + (wheel < 0 ? 1 : -1)));
            layout();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            back();
        }
    }

    private void back() {
        if (previousMode!=null) { revertMode(); return; }
        VideoProfile.save();
        if (page != null) {
            page = null;
            scroll = 0;
            initGui();
        } else {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        if (pending != null) {
            Runnable r = pending;
            pending = null;
            r.run();
        }
        drawDefaultBackground();
        String title = "Video Settings";
        if (page != null) {
            for (String[] p : PAGES) {
                if (p[0].equals(page)) { title = p[1]; break; }
            }
        }
        if ("Display".equals(page)) title=previousMode!=null ? "Keep this resolution? "+Math.max(0,(confirmUntil-System.currentTimeMillis()+999)/1000)+"s"
            : resolutionError==null ? "Display Resolution" : resolutionError;
        if (maxScroll()>0) title+="   /   Scroll "+(scroll+1)+" of "+(maxScroll()+1);
        drawCenteredString(fontRendererObj, title, width / 2, 12, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawTooltipIfHovered(mouseX, mouseY);
    }

    private void drawTooltipIfHovered(int mouseX, int mouseY) {
        GuiButton over = null;
        for (Object obj : buttonList) {
            GuiButton b = (GuiButton) obj;
            if (b.visible && b.isMouseOver()) {
                over = b;
                break;
            }
        }
        if (over != hovered) {
            hovered = over;
            hoverStart = System.currentTimeMillis();
        }
        if (hovered == null || System.currentTimeMillis() - hoverStart < HOVER_MS) return;
        String tip = hovered instanceof TipButton ? ((TipButton) hovered).tip
            : (hovered instanceof SliderButton ? ((SliderButton) hovered).tip : null);
        if (tip == null || tip.isEmpty()) return;

        List<String> lines = fontRendererObj.listFormattedStringToWidth(tip, 220);
        int boxW = 0;
        for (String line : lines) boxW = Math.max(boxW, fontRendererObj.getStringWidth(line));
        int boxH = lines.size() * 10 + 8;
        int tx = Math.min(mouseX + 8, width - boxW - 14);
        int ty = Math.min(mouseY + 12, height - boxH - 6);
        AetherTheme theme = AetherTheme.current();
        Gui.drawRect(tx, ty, tx + boxW + 10, ty + boxH, (theme.bg & 0x00FFFFFF) | 0xE8000000);
        Gui.drawRect(tx, ty, tx + boxW + 10, ty + 1, theme.accent);
        for (int i = 0; i < lines.size(); i++) {
            fontRendererObj.drawStringWithShadow(lines.get(i), tx + 5, ty + 5 + i * 10, theme.text);
        }
    }

    private static String boolStr(boolean v) { return v ? "ON" : "OFF"; }
    private static String aoLabel(int v) { return v == 0 ? "Off" : (v == 1 ? "Minimum" : "Maximum"); }
    private static String guiScaleLabel(int v) { return v == 0 ? "Auto" : (v == 1 ? "Small" : (v == 2 ? "Normal" : "Large")); }
    private static String cloudsLabel(int v) { return v == 0 ? "Off" : (v == 1 ? "Fast" : "Fancy"); }

    private static final class TipButton extends GuiButton {
        final String tip;
        final Runnable onClick;
        java.util.function.Supplier<String> labelFn;

        TipButton(int id, String label, String tip, Runnable onClick) {
            this(id, BUTTON_W, label, tip, onClick);
        }

        TipButton(int id, int w, String label, String tip, Runnable onClick) {
            super(id, 0, 0, w, 20, label);
            this.tip = tip;
            this.onClick = onClick;
        }
    }

    private static final class SliderButton extends GuiButton {
        private final String name;
        private final float min, max, step;
        private final java.util.function.Supplier<Float> getter;
        private final java.util.function.Consumer<Float> setter;
        private final java.util.function.Function<Float, String> fmt;
        final String tip;
        private boolean dragging;
        private float value;

        SliderButton(int id, String name, float min, float max, float step,
                     java.util.function.Supplier<Float> getter,
                     java.util.function.Consumer<Float> setter,
                     java.util.function.Function<Float, String> fmt,
                     String tip) {
            super(id, 0, 0, BUTTON_W, 20, "");
            this.name = name;
            this.min = min;
            this.max = max;
            this.step = step;
            this.getter = getter;
            this.setter = setter;
            this.fmt = fmt;
            this.tip = tip;
            this.value = clamp(getter.get());
            this.displayString = name + ": " + fmt.apply(this.value);
        }

        private float clamp(float v) {
            float stepped = Math.round((v - min) / step) * step + min;
            return Math.max(min, Math.min(max, stepped));
        }

        private void updateFromMouse(int mouseX) {
            float norm = (float) (mouseX - (xPosition + 4)) / Math.max(1, width - 8);
            norm = Math.max(0F, Math.min(1F, norm));
            float next = clamp(min + norm * (max - min));
            if (Math.abs(next - value) > 0.001F) {
                value = next;
                setter.accept(value);
                displayString = name + ": " + fmt.apply(value);
            }
        }

        @Override
        protected int getHoverState(boolean mouseOver) {
            return 0;
        }

        @Override
        protected void mouseDragged(Minecraft mc, int mouseX, int mouseY) {
            if (!visible) return;
            if (dragging) updateFromMouse(mouseX);
            mc.getTextureManager().bindTexture(buttonTextures);
            GlStateManager.color(1F, 1F, 1F, 1F);
            float norm = (value - min) / Math.max(0.001F, max - min);
            int kx = xPosition + Math.round(norm * (width - 8));
            drawTexturedModalRect(kx, yPosition, 0, 66, 4, 20);
            drawTexturedModalRect(kx + 4, yPosition, 196, 66, 4, 20);
        }

        @Override
        public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
            if (super.mousePressed(mc, mouseX, mouseY)) {
                dragging = true;
                updateFromMouse(mouseX);
                return true;
            }
            return false;
        }

        @Override
        public void mouseReleased(int mouseX, int mouseY) {
            dragging = false;
        }
    }
}
