package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Fast Clouds module.
 * <p>
 * Fancy clouds in vanilla start a new draw call for every one of the 64 cloud cells in
 * each pass. The renderer in {@code CloudRenderer} builds the same cells into one buffer and
 * sends one draw call per pass. The optional simple mode also skips the many vertical wall
 * quads and draws only the cloud top and bottom faces.
 * <p>
 * All drawing uses the vanilla {@code Tessellator} and {@code GlStateManager}, so it also
 * works when Astatine translates the frame to Vulkan.
 */
public class FastCloudsModule extends AbstractModule {

    public static final String ID = "fast_clouds";

    public FastCloudsModule() {
        super(ModuleMetadata.builder(ID, "Fast Clouds")
            .category(ModuleCategory.PERFORMANCE)
            .description("Batches fancy clouds and can skip the cloud wall quads")
            .build());

        addBool("simple", "Skip Cloud Walls", false)
            .description("Draw only cloud tops and bottoms; much fewer vertices, close to the vanilla look");
    }
}
