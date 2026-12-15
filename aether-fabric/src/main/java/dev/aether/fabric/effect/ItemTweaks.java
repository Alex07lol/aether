package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ItemTweaksModule;

/** Settings helpers for {@link ItemTweaksModule}, used by the item render mixins. */
public final class ItemTweaks {

    private ItemTweaks() {
    }

    public static boolean active() {
        AbstractModule module = AbstractModule.getModule(ItemTweaksModule.ID);
        return module != null && module.isEnabled();
    }

    /** True when dropped items should not bob up and down. */
    public static boolean holdStill() {
        AbstractModule module = AbstractModule.getModule(ItemTweaksModule.ID);
        return module != null && module.isEnabled() && module.boolValue("holdStill", false);
    }

    /** Scale for dropped items; 1 means vanilla. */
    public static float itemScale() {
        AbstractModule module = AbstractModule.getModule(ItemTweaksModule.ID);
        if (module == null || !module.isEnabled()) {
            return 1.0F;
        }
        return module.intValue("size", 100) / 100.0F;
    }

    /** Scale for the first-person held item; 1 means vanilla. */
    public static float heldScale() {
        AbstractModule module = AbstractModule.getModule(ItemTweaksModule.ID);
        if (module == null || !module.isEnabled()) {
            return 1.0F;
        }
        return module.intValue("heldSize", 100) / 100.0F;
    }
}
