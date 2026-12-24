package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Fast Weather module.
 * <p>
 * Caches the biome, precipitation height, rain/snow kind and lightmap of each rain column,
 * then draws all rain columns and all snow columns in two batches. Every column keeps the
 * vanilla random seed and geometry, so the drops stay in the same places.
 * <p>
 * The drawing uses the vanilla {@code Tessellator} and {@code GlStateManager} only, so it
 * also works when Astatine translates the frame to Vulkan.
 */
public class FastWeatherModule extends AbstractModule {

    public static final String ID = "fast_weather";

    public FastWeatherModule() {
        super(ModuleMetadata.builder(ID, "Fast Weather")
            .category(ModuleCategory.PERFORMANCE)
            .description("Caches rain and snow columns and draws them in two batches")
            .build());

        addNumber("refreshMs", "Cache Refresh", 500, 100, 2000, 100)
            .description("Milliseconds between checks for new blocks under the rain");
    }
}
