package dev.aether;

import dev.aether.config.ClientPreferences;
import dev.aether.config.ConfigDocument;
import dev.aether.config.ConfigSchema;
import dev.aether.config.JsonConfigStore;
import dev.aether.config.ModuleConfigIndex;
import dev.aether.config.ProfileStore;
import dev.aether.config.property.Property;
import dev.aether.cosmetic.CosmeticLibrary;
import dev.aether.event.EventBus;
import dev.aether.fairplay.FairPlayPolicy;
import dev.aether.hud.HudAnchorGraph;
import dev.aether.hud.HudGroups;
import dev.aether.hud.HudHistory;
import dev.aether.hud.HudLayout;
import dev.aether.hud.HudPresets;
import dev.aether.hud.HudRegistry;
import dev.aether.input.ModuleInputRouter;
import dev.aether.keybind.KeybindBinding;
import dev.aether.keybind.KeybindManager;
import dev.aether.keybind.KeybindRegistry;
import dev.aether.module.ClientModule;
import dev.aether.module.ModuleRegistry;
import dev.aether.module.builtin.BuiltInModules;
import dev.aether.module.setting.Setting;
import dev.aether.rendering.RendererManager;
import dev.aether.rendering.RendererMode;
import dev.aether.runtime.ClientVersion;
import dev.aether.runtime.PlatformDetector;
import dev.aether.runtime.PlatformInfo;
import dev.aether.screenshot.ScreenshotManager;
import dev.aether.screenshot.ScreenshotStore;
import dev.aether.theme.AetherTheme;
import dev.aether.theme.ThemeDefinition;
import dev.aether.theme.ThemeManager;
import dev.aether.ui.CommandPalette;
import dev.aether.waypoint.WaypointManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AetherClient {
    private final ClientVersion version;
    private final EventBus eventBus;
    private final ModuleRegistry modules;
    private final HudLayout hudLayout;
    private final AetherTheme defaultTheme;
    private AetherTheme cachedTheme;
    private final ThemeManager themes = new ThemeManager();
    private final JsonConfigStore configStore;
    private final PlatformInfo platform;
    private final CosmeticLibrary cosmetics;
    private final ClientPreferences preferences = new ClientPreferences();
    private final ProfileStore profiles = new ProfileStore();
    private final WaypointManager waypoints = new WaypointManager();
    private final ScreenshotManager screenshots;
    private final ModuleInputRouter input = new ModuleInputRouter();

    /* ── the centralised framework ──────────────────────────────────────── */

    /** Every module setting and client option, as one typed, searchable model. */
    private final ModuleConfigIndex configIndex;
    /** Every bindable action, centralised instead of living inside each module's settings. */
    private final KeybindRegistry keybindRegistry = new KeybindRegistry();
    private final KeybindManager keybindManager = new KeybindManager(keybindRegistry);
    /** Which registered keybind id belongs to which module setting, so a binding can round-trip. */
    private final Map<String, String[]> keybindSettings = new LinkedHashMap<String, String[]>();

    private final HudRegistry hudRegistry;
    private final HudAnchorGraph hudAnchors = new HudAnchorGraph();
    private final HudGroups hudGroups = new HudGroups();
    private final HudHistory hudHistory = new HudHistory();
    private final HudPresets hudPresets = new HudPresets();

    /** The renderer choice, its capability probe and its diagnostics. */
    private final RendererManager renderer = new RendererManager();

    /** Client-wide options, so the palette and the settings model can see them. */
    private final ConfigSchema clientSchema = ConfigSchema.builder("aether", "Aether Client")
        .description("Options that belong to the client itself rather than to one module.")
        .add(Property.choice("renderer", "Renderer", RendererMode.OPENGL.name(),
            RendererMode.OPENGL.name(), RendererMode.VULKAN.name())
            .description("OpenGL is the stable renderer; Vulkan needs the Aether native runtime.")
            .section("Rendering").order(0))
        .add(Property.bool("save_on_close", "Save on close", true)
            .description("Write the configuration when the menu closes.")
            .section("General").order(1))
        .add(Property.bool("show_tooltips", "Show tooltips", true)
            .description("Explain controls on hover where available.")
            .section("General").order(2))
        .add(Property.bool("invert_scroll", "Invert scroll", false)
            .description("Scroll like a trackpad instead of like vanilla Minecraft.")
            .section("General").order(3))
        .build();

    private final CommandPalette palette;

    public AetherClient(Path configFile) {
        this.version = ClientVersion.current();
        this.eventBus = new EventBus();
        this.modules = new ModuleRegistry(FairPlayPolicy.standard());
        this.hudLayout = new HudLayout(4);
        this.defaultTheme = AetherTheme.of(themes.active());
        this.configStore = new JsonConfigStore(configFile);
        this.platform = PlatformDetector.detect();
        Path baseDirectory = configFile.getParent() == null
            ? configFile.toAbsolutePath().getParent() : configFile.getParent();
        this.cosmetics = new CosmeticLibrary(baseDirectory.resolve("cosmetics"));
        this.screenshots = new ScreenshotManager(modules, new ScreenshotStore(baseDirectory.resolve("screenshots")));
        BuiltInModules.registerAll(modules, hudLayout);

        // The defaults are captured here, after the modules declare their HUD elements and before
        // the saved config moves them, so "Reset" restores what the build ships.
        this.hudRegistry = HudRegistry.capture(modules, hudLayout);
        this.configIndex = new ModuleConfigIndex(modules);
        this.configIndex.registerSchema(clientSchema);
        registerModuleKeybinds();
        this.palette = new CommandPalette().addPages().addConfig(configIndex).addKeybinds(keybindRegistry);
        this.palette.reset();
    }

    public void start() throws IOException {
        ConfigDocument config = ConfigDocument.empty();
        if (configStore.exists()) {
            // loadOrRecover falls back to the .bak copy when a save was interrupted, so a corrupt
            // file costs the player their last session rather than their whole configuration.
            config = configStore.loadOrRecover();
        }
        cosmetics.load();
        cosmetics.applyConfig(config);
        modules.applyConfig(config);
        themes.applyConfig(config);
        preferences.applyConfig(config);
        profiles.applyConfig(config);
        hudLayout.applyConfig(config);
        waypoints.applyConfig(config);
        hudPresets.applyConfig(config);
        renderer.applyConfig(config);
        applyStoredKeybinds(config);
        configIndex.pull();
        refreshClientSchema();
    }

    public void save() throws IOException {
        ConfigDocument.Builder builder = ConfigDocument.builder();
        builder.putAll(modules.toConfig().values());
        builder.putAll(hudLayout.toConfig().values());
        cosmetics.writeConfig(builder);
        themes.writeConfig(builder);
        preferences.writeConfig(builder);
        profiles.writeConfig(builder);
        waypoints.writeConfig(builder);
        hudPresets.writeConfig(builder);
        renderer.writeConfig(builder);
        for (Map.Entry<String, String> binding : keybindRegistry.changedBindings().entrySet()) {
            builder.put("keybind." + binding.getKey(), binding.getValue());
        }
        configStore.save(builder.build());
    }

    public ClientVersion version() {
        return version;
    }

    public EventBus eventBus() {
        return eventBus;
    }

    public ModuleRegistry modules() {
        return modules;
    }

    /**
     * The gate every module keybind goes through. The bridge feeds it the current screen, the GUI
     * feeds it keybind captures, and the modules read their keys through it - see
     * {@link ModuleInputRouter} for why that is one object instead of a check per module.
     */
    public ModuleInputRouter input() {
        return input;
    }

    public HudLayout hudLayout() {
        return hudLayout;
    }

    /**
     * @return the palette of the theme the player chose on the Appearance screen, or the built-in
     *     default palette when the default is active. Adapters render from this so a theme
     *     switch changes the actual UI instead of only storing a flag.
     *     <p>
     *     The result is cached and the same instance is handed out while the active theme does
     *     not change, because renderers call this every frame and comparing identity is the
     *     cheapest way for a screen to notice a theme switch.
     */
    public AetherTheme theme() {
        ThemeDefinition active = themes.active();
        if (active == null) {
            return defaultTheme;
        }
        if (cachedTheme == null || !active.id().equals(cachedTheme.id())) {
            this.cachedTheme = AetherTheme.of(active);
        }
        return cachedTheme;
    }

    /** The theme system's own state, outside the module registry. See {@link ThemeManager}. */
    public ThemeManager themes() {
        return themes;
    }

    public PlatformInfo platform() {
        return platform;
    }

    public CosmeticLibrary cosmetics() {
        return cosmetics;
    }

    /** The client-wide options that belong to Aether itself, not to any one module. */
    public ClientPreferences preferences() {
        return preferences;
    }

    /** Named snapshots of the module configuration, stored inside the same config file. */
    public ProfileStore profiles() {
        return profiles;
    }

    /** Saved locations, stored inside the same config file. */
    public WaypointManager waypoints() {
        return waypoints;
    }

    /** The async screenshot pipeline; the capture call belongs on the render thread only. */
    public ScreenshotManager screenshots() {
        return screenshots;
    }

    public Path configFile() {
        return configStore.file();
    }

    /* ── configuration model ────────────────────────────────────────────── */

    /** The one typed settings model every screen, search and profile path reads. */
    public ModuleConfigIndex config() {
        return configIndex;
    }

    /** Client-wide options as a schema, kept in step with the live managers. */
    public ConfigSchema clientSchema() {
        return clientSchema;
    }

    /**
     * Writes a client-wide option.
     *
     * @throws IllegalArgumentException when the id is not a client option or the value is invalid
     */
    public void setClientProperty(String propertyId, Object value) {
        Property property = clientSchema.get(propertyId);
        String problem = property.validate(value);
        if (problem != null) {
            throw new IllegalArgumentException(problem);
        }
        if ("renderer".equals(propertyId)) {
            renderer.select(RendererMode.fromKey(String.valueOf(value)));
        } else if ("save_on_close".equals(propertyId)) {
            preferences.setSaveOnClose(Boolean.parseBoolean(String.valueOf(value)));
        } else if ("show_tooltips".equals(propertyId)) {
            preferences.setShowTooltips(Boolean.parseBoolean(String.valueOf(value)));
        } else if ("invert_scroll".equals(propertyId)) {
            preferences.setInvertScroll(Boolean.parseBoolean(String.valueOf(value)));
        }
        refreshClientSchema();
    }

    /** Copies live state into the client schema; called after load, after a change and before a read. */
    public void refreshClientSchema() {
        Property rendererProperty = clientSchema.find("renderer");
        if (rendererProperty != null) {
            rendererProperty.set(renderer.requestedMode().name());
        }
        Property saveOnClose = clientSchema.find("save_on_close");
        if (saveOnClose != null) {
            saveOnClose.set(Boolean.valueOf(preferences.saveOnClose()));
        }
        Property tooltips = clientSchema.find("show_tooltips");
        if (tooltips != null) {
            tooltips.set(Boolean.valueOf(preferences.showTooltips()));
        }
        Property invertScroll = clientSchema.find("invert_scroll");
        if (invertScroll != null) {
            invertScroll.set(Boolean.valueOf(preferences.invertScroll()));
        }
    }

    /* ── keybinds ───────────────────────────────────────────────────────── */

    public KeybindRegistry keybinds() {
        return keybindRegistry;
    }

    public KeybindManager keybindManager() {
        return keybindManager;
    }

    /**
     * Mirrors every module's KEYBIND setting into the central registry, keeping the mapping needed
     * to write a new binding back to the setting that owns it.
     */
    private void registerModuleKeybinds() {
        for (ClientModule module : modules.all()) {
            for (Setting<?> setting : module.settings()) {
                if (setting.type() != Setting.SettingType.KEYBIND) {
                    continue;
                }
                String id = module.metadata().id() + "." + setting.id();
                int code = setting.defaultValue() instanceof Number
                    ? ((Number) setting.defaultValue()).intValue() : 0;
                keybindRegistry.register(id, module.metadata().name() + " - " + setting.label(),
                    categoryLabel(module.metadata().category()), KeybindBinding.fromLegacy(code));
                keybindSettings.put(id, new String[] {module.metadata().id(), setting.id()});
            }
        }
    }

    private void applyStoredKeybinds(ConfigDocument config) {
        Map<String, String> stored = new LinkedHashMap<String, String>();
        for (Map.Entry<String, String> entry : config.values().entrySet()) {
            if (entry.getKey().startsWith("keybind.")) {
                stored.put(entry.getKey().substring("keybind.".length()), entry.getValue());
            }
        }
        if (!stored.isEmpty()) {
            keybindRegistry.applyBindings(stored);
        }
        // Mirror the module settings, which are still the value the gameplay path reads.
        for (Map.Entry<String, String[]> mapping : keybindSettings.entrySet()) {
            KeybindRegistry.Entry entry = keybindRegistry.find(mapping.getKey());
            if (entry != null) {
                writeBindingToSetting(mapping.getValue(), entry.binding());
            }
        }
    }

    /**
     * Binds an action centrally and, when a module setting owns it, updates that setting too.
     * <p>
     * The setting is the value the in-game polling path reads (Keyboard state against the stored
     * code), so leaving it out of step would make the Keybinds page cosmetic. A mouse binding has no
     * numeric form in the legacy setting, so it stays a registry-only binding - the modules keep
     * polled keyboard state, which is documented behaviour rather than a silent half-feature.
     */
    public void setKeybind(String id, KeybindBinding binding) {
        keybindRegistry.bind(id, binding);
        String[] mapping = keybindSettings.get(id);
        if (mapping != null) {
            writeBindingToSetting(mapping, binding);
        }
    }

    private void writeBindingToSetting(String[] mapping, KeybindBinding binding) {
        if (binding.device() != KeybindBinding.Device.KEYBOARD) {
            return;
        }
        ClientModule module = modules.get(mapping[0]);
        for (Setting<?> setting : module.settings()) {
            if (setting.id().equals(mapping[1])) {
                setting.restoreValue(String.valueOf(binding.legacyCode()));
                return;
            }
        }
    }

    /** Resets every binding, and the settings that mirror them, to the build's defaults. */
    public void resetKeybinds() {
        keybindRegistry.resetAll();
        for (Map.Entry<String, String[]> mapping : keybindSettings.entrySet()) {
            KeybindRegistry.Entry entry = keybindRegistry.find(mapping.getKey());
            if (entry != null) {
                writeBindingToSetting(mapping.getValue(), entry.binding());
            }
        }
    }

    /* ── HUD framework ──────────────────────────────────────────────────── */

    public HudRegistry hudRegistry() {
        return hudRegistry;
    }

    public HudAnchorGraph hudAnchors() {
        return hudAnchors;
    }

    public HudGroups hudGroups() {
        return hudGroups;
    }

    public HudHistory hudHistory() {
        return hudHistory;
    }

    public HudPresets hudPresets() {
        return hudPresets;
    }

    /* ── search ─────────────────────────────────────────────────────────── */

    /** The Ctrl+K model, filled from the live configuration, keybinds and navigation. */
    public CommandPalette palette() {
        return palette;
    }

    /* ── renderer ───────────────────────────────────────────────────────── */

    public RendererManager renderer() {
        return renderer;
    }

    /* ── full profiles ──────────────────────────────────────────────────── */

    /**
     * Captures everything a profile is allowed to carry - module state, HUD geometry, theme,
     * preferences, keybinds and the renderer choice - into one named snapshot.
     */
    public boolean saveProfile(String name) {
        ConfigDocument.Builder builder = ConfigDocument.builder();
        builder.putAll(modules.toConfig().values());
        builder.putAll(hudLayout.toConfig().values());
        themes.writeConfig(builder);
        preferences.writeConfig(builder);
        renderer.writeConfig(builder);
        for (Map.Entry<String, String> binding : keybindRegistry.changedBindings().entrySet()) {
            builder.put("keybind." + binding.getKey(), binding.getValue());
        }
        return profiles.saveSnapshot(name, builder.build().values());
    }

    /**
     * Applies a full profile through each manager's own config path, so every value is normalised
     * the way a loaded config would be.
     *
     * @return false when there is no such profile
     */
    public boolean applyProfile(String name) {
        Map<String, String> snapshot = profiles.stored(name);
        if (snapshot.isEmpty()) {
            return false;
        }
        ConfigDocument document = ConfigDocument.builder().putAll(snapshot).build();
        modules.applyConfig(document);
        hudLayout.applyConfig(document);
        themes.applyConfig(document);
        preferences.applyConfig(document);
        renderer.applyConfig(document);
        applyStoredKeybinds(document);
        configIndex.pull();
        refreshClientSchema();
        return true;
    }

    /** @return the renderer decision, for a log line at launch. */
    public String rendererSummary() {
        return renderer.launchDescription();
    }

    private static String categoryLabel(ClientModule.ModuleCategory category) {
        switch (category) {
            case HUD: return "HUD";
            case PVP: return "PvP";
            case PERFORMANCE: return "Performance";
            case GRAPHICS: return "Graphics";
            case RENDER: return "Render";
            case INTERFACE: return "Interface";
            case COSMETICS: return "Cosmetics";
            case MOVEMENT: return "Movement";
            case AUDIO: return "Audio";
            case ACCESSIBILITY: return "Accessibility";
            case THEMES: return "Themes";
            case GENERAL:
            default:
                return "General";
        }
    }
}
