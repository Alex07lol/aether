package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * Item Model Cache module - remembers the baked item model for each item and damage value, so
 * the item model table is not searched again for every icon, held item and dropped item.
 * <p>
 * Written for Aether from the behaviour of luka's hcfopt ItemModelCache (GPL-3.0, read only). The
 * kept answers drop when the model table changes.
 */
public class ItemModelCacheModule extends AbstractModule {

    public static final String ID = "item_model_cache";

    public ItemModelCacheModule() {
        super(ModuleMetadata.builder(ID, "Item Model Cache")
            .category(ModuleCategory.PERFORMANCE)
            .description("Remembers item models instead of looking them up for every draw")
            .build());
    }
}
