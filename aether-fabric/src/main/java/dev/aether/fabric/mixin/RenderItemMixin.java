package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.GlintTint;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.util.ResourceLocation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Glint Color: {@code RenderItem.renderEffect} draws the enchantment shine on every enchanted item
 * stack. This mixin hides that draw when No Glint is on and swaps the glint texture for the
 * module's tinted copy otherwise.
 */
@Mixin(RenderItem.class)
public abstract class RenderItemMixin {

    @Inject(method = "renderEffect", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$noGlint(IBakedModel model, CallbackInfo ci) {
        if (GlintTint.hidden()) {
            ci.cancel();
        }
    }

    @Redirect(
        method = "renderEffect",
        require = 1,
        at = @At(
            value = "FIELD",
            opcode = Opcodes.GETSTATIC,
            target = "Lnet/minecraft/client/renderer/entity/RenderItem;RES_ITEM_GLINT:Lnet/minecraft/util/ResourceLocation;"
        )
    )
    private ResourceLocation aether$glintTexture() {
        return GlintTint.texture();
    }
}
