package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Entity culling: stops drawing living entities that are out of range or behind solid blocks.
 * <p>
 * Only mobs are culled. Players carry Aether's own world-last overlays - custom name tags and
 * cosmetic layers - which draw outside the entity pass, so hiding a player's model would leave those
 * floating in the air. That is why {@code EntityPlayer} is exempt in the render hook rather than a
 * separate setting here: a switch that produced floating capes would be a bug, not a choice.
 */
public class EntityCullingModule extends AbstractModule {

    public static final String ID = "performance.entity_culling";

    public EntityCullingModule() {
        super(ModuleMetadata.builder(ID, "Entity Culling")
            .category(ModuleCategory.PERFORMANCE)
            .description("Skips drawing mobs that are too far away or hidden behind solid blocks.")
            .build());

        addNumber("max_distance", "Cull Distance", 64, 16, 128, 4);
        addBool("skip_hidden", "Skip Behind Blocks", true);
    }
}
