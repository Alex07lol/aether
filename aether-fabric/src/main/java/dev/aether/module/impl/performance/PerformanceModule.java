package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.client.Minecraft;

/**
 * Render-distance performance settings.
 *
 * <p>The module's settings are applied to the game's own render distance by {@link #apply}, which
 * the client shell runs once per tick: the value (capped by the selected tier) is written to
 * {@code GameSettings.renderDistanceChunks} and the chunk renderers are reloaded when it changes.
 * Entity culling lives in {@link EntityCullingModule}, which is hooked into the render manager.</p>
 */
public class PerformanceModule extends AbstractModule {

    public static final String ID = "performance";

    /** Tier presets, ordered from smallest to largest. */
    public static final String[] TIERS = {"Tiny", "Small", "Medium", "Large", "Giant", "Custom"};

    private static int appliedDistance = -1;

    public PerformanceModule() {
        super(ModuleMetadata.builder(ID, "Performance")
            .category(ModuleCategory.PERFORMANCE)
            .description("Sets the chunk render distance, optionally capped by a tier")
            .build());

        addNumber("renderDistance", "Render Distance", 12, 1, 32, 1)
            .description("Chunks loaded and drawn (1-32)");
        addChoice("renderDistanceTier", "Render Distance Tier", "Custom", TIERS)
            .description("Caps render distance at the tier's limit");
    }

    /**
     * Writes the module's render distance into the game settings. Safe to call every tick; the
     * expensive renderer reload only happens when the effective value changes.
     *
     * @param mc the running client, or null
     */
    public static void apply(Minecraft mc) {
        if (mc == null || mc.gameSettings == null || !isActive()) {
            return;
        }
        int requested = intSetting("renderDistance", 12);
        int tier = tierLimit(stringSetting("renderDistanceTier", "Custom"));
        int effective = Math.max(1, Math.min(32, Math.min(requested, tier)));
        if (effective == mc.gameSettings.renderDistanceChunks) {
            appliedDistance = effective;
            return;
        }
        mc.gameSettings.renderDistanceChunks = effective;
        mc.gameSettings.saveOptions();
        if (mc.renderGlobal != null) {
            mc.renderGlobal.loadRenderers();
        }
        if (effective != appliedDistance) {
            System.out.println("[Aether] render distance applied: " + effective + " chunks");
        }
        appliedDistance = effective;
    }

    /** @return the chunk cap implied by the tier, or 32 for Custom. */
    public static int tierLimit(String tier) {
        if (tier == null) {
            return 32;
        }
        switch (tier) {
            case "Tiny":
                return 4;
            case "Small":
                return 8;
            case "Medium":
                return 12;
            case "Large":
                return 16;
            case "Giant":
                return 20;
            default:
                return 32;
        }
    }

    private static boolean isActive() {
        AbstractModule module = AbstractModule.getModule(ID);
        return module != null && module.isEnabled();
    }

    private static int intSetting(String id, int fallback) {
        AbstractModule module = AbstractModule.getModule(ID);
        return module == null ? fallback : module.intValue(id, fallback);
    }

    private static String stringSetting(String id, String fallback) {
        AbstractModule module = AbstractModule.getModule(ID);
        if (module == null) {
            return fallback;
        }
        for (dev.aether.module.setting.Setting<?> setting : module.settings()) {
            if (setting.id().equals(id) && setting.value() instanceof String) {
                return (String) setting.value();
            }
        }
        return fallback;
    }
}
