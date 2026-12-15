package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.HitColorModule;

/**
 * Colour and strength of the hurt flash for {@link HitColorModule}. Each method returns the
 * vanilla constant when the module is off, so the caller never needs its own branch.
 */
public final class HitColor {

    private HitColor() {
    }

    private static AbstractModule module() {
        AbstractModule module = AbstractModule.getModule(HitColorModule.ID);
        return module != null && module.isEnabled() ? module : null;
    }

    public static float red(float original) {
        AbstractModule module = module();
        return module == null ? original : (module.intValue("color", 0xFFFF0000) >> 16 & 255) / 255.0F;
    }

    public static float green(float original) {
        AbstractModule module = module();
        return module == null ? original : (module.intValue("color", 0xFFFF0000) >> 8 & 255) / 255.0F;
    }

    public static float blue(float original) {
        AbstractModule module = module();
        return module == null ? original : (module.intValue("color", 0xFFFF0000) & 255) / 255.0F;
    }

    public static float alpha(float original) {
        AbstractModule module = module();
        return module == null ? original : module.intValue("alpha", 30) / 100.0F;
    }
}
