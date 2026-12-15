package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ItemPhysicsModule;

/** Spin angle for {@link ItemPhysicsModule}, used by RenderEntityItemMixin. */
public final class ItemPhysics {

    private ItemPhysics() {
    }

    public static boolean active() {
        AbstractModule module = AbstractModule.getModule(ItemPhysicsModule.ID);
        return module != null && module.isEnabled();
    }

    /** Current spin angle in degrees: wall-clock time times the Spin Speed setting. */
    public static float spinAngle() {
        AbstractModule module = AbstractModule.getModule(ItemPhysicsModule.ID);
        float speed = module == null ? 45.0F : module.intValue("speed", 45);
        return (System.currentTimeMillis() % 360000L) / 1000.0F * speed % 360.0F;
    }
}
