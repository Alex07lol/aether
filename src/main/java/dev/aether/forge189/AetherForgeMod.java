package dev.aether.forge189;

import dev.aether.AetherClient;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.FMLCommonHandler;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLInitializationEvent;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.event.FMLServerStoppingEvent;

import java.io.File;
import java.io.IOException;

@Mod(
    modid = ForgeAetherConstants.MOD_ID,
    name = ForgeAetherConstants.MOD_NAME,
    version = ForgeAetherConstants.VERSION,
    acceptedMinecraftVersions = "[1.8.9]",
    clientSideOnly = true
)
public final class AetherForgeMod {
    private AetherClient client;

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent event) {
        File aetherDir = new File(event.getModConfigurationDirectory(), ForgeAetherConstants.MOD_ID);
        client = new AetherClient(new File(aetherDir, "client.json").toPath());
        try {
            client.start();
        } catch (IOException exception) {
            throw new IllegalStateException("Failed to load Aether configuration.", exception);
        }
        reportRenderer(aetherDir.toPath());
        installShutdownSave();
    }

    @Mod.EventHandler
    public void init(FMLInitializationEvent event) {
        ForgeKeyBindings keyBindings = new ForgeKeyBindings();
        keyBindings.register();

        // Every screen and the HUD render their colours from the shared AetherUi token hub,
        // so it needs the client before the first frame is drawn.
        AetherUi.bind(client);

        // The renderer needs the bridge to read live combat/toggle state (combo counter,
        // toggled sprint and sneak), so the bridge has to exist first.
        ForgeClientEventBridge clientEventBridge = new ForgeClientEventBridge(client, keyBindings);
        ForgeHudRenderer hudRenderer = new ForgeHudRenderer(client, clientEventBridge);
        ForgeHudEventBridge hudEventBridge = new ForgeHudEventBridge(client, hudRenderer);
        hudEventBridge.bind(clientEventBridge);
        MinecraftForge.EVENT_BUS.register(hudEventBridge);
        MinecraftForge.EVENT_BUS.register(new ForgeGuiEventBridge(client));
        MinecraftForge.EVENT_BUS.register(clientEventBridge);
        FMLCommonHandler.instance().bus().register(clientEventBridge);

        // TEMPORARY dev-only visual debugger for the UI work (see the class javadoc).
        if (System.getProperty("aether.debugShots") != null) {
            FMLCommonHandler.instance().bus().register(new AetherVisualDebugHook(client));
        }
    }

    @Mod.EventHandler
    public void serverStopping(FMLServerStoppingEvent event) {
        if (client != null && client.screenshots() != null) {
            client.screenshots().shutdown();
        }
        saveQuietly();
    }

    /**
     * Records which renderer this launch will use and writes the graphics diagnostics next to the
     * config.
     * <p>
     * This is the launch-path half of the renderer choice: the client always starts on a backend it
     * can actually use (OpenGL is the built-in one, Vulkan only when a real backend is present), and
     * the decision - including a fallback and its reason - is written where a bug report can find it.
     * Nothing here forces a backend, so a missing Vulkan runtime can never stop the game from
     * starting.
     */
    private void reportRenderer(java.nio.file.Path configDirectory) {
        System.out.println("[Aether] Renderer: " + client.rendererSummary());
        try {
            client.renderer().flushDiagnostics(configDirectory);
        } catch (RuntimeException ignored) {
            // Diagnostics are a convenience; a read-only folder must not break startup.
        }
    }

    private void installShutdownSave() {
        Runtime.getRuntime().addShutdownHook(new Thread(new Runnable() {
            public void run() {
                saveQuietly();
            }
        }, "Aether Config Save"));
    }

    private void saveQuietly() {
        if (client == null) {
            return;
        }
        try {
            client.save();
        } catch (IOException ignored) {
            // Forge will continue shutdown even if local config persistence fails.
        }
    }
}
