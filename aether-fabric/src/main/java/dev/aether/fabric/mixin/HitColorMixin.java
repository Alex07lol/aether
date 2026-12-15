package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.HitColor;
import net.minecraft.client.renderer.entity.RendererLivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/**
 * Hit Color: replaces the four constants of the hurt flash colour in
 * {@code RendererLivingEntity.setBrightness} (1, 0, 0 at 0.3). When the module is off each
 * handler returns the original constant.
 * <p>
 * Ordinals follow the bytecode order: red is the first 1.0F, green the first 0.0F, blue the
 * second 0.0F, and 0.3F appears once.
 */
@Mixin(RendererLivingEntity.class)
public abstract class HitColorMixin {

    @ModifyConstant(method = "setBrightness", constant = @Constant(floatValue = 1.0F, ordinal = 0), require = 1)
    private float aether$flashRed(float original) {
        return HitColor.red(original);
    }

    @ModifyConstant(method = "setBrightness", constant = @Constant(floatValue = 0.0F, ordinal = 0), require = 1)
    private float aether$flashGreen(float original) {
        return HitColor.green(original);
    }

    @ModifyConstant(method = "setBrightness", constant = @Constant(floatValue = 0.0F, ordinal = 1), require = 1)
    private float aether$flashBlue(float original) {
        return HitColor.blue(original);
    }

    @ModifyConstant(method = "setBrightness", constant = @Constant(floatValue = 0.3F, ordinal = 0), require = 1)
    private float aether$flashAlpha(float original) {
        return HitColor.alpha(original);
    }
}
