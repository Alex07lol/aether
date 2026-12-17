package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.ItemTweaks;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.LowFireModule;
import dev.aether.module.impl.graphics.ViewModelModule;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Old Animations: while a use item (blocking with a sword, eating, drinking) owns the first-person
 * hand pose, vanilla passes a swing progress of 0 to {@code transformFirstPersonItem}, so the arm
 * swing that Block Hitting starts never shows. This replaces that swing argument with the
 * player's real swing progress while Block Hitting is on and an item is in use.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {

    @ModifyArg(
        method = "renderItemInFirstPerson",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemRenderer;transformFirstPersonItem(FF)V"
        ),
        index = 1,
        require = 1
    )
    private float aether$swingOverUse(float swing) {
        return OldAnimations.firstPersonSwing(swing);
    }

    /** View Model: skip the whole first-person hand draw when Hide Hand is on. */
    @Inject(method = "renderItemInFirstPerson", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideHand(float partialTicks, CallbackInfo ci) {
        AbstractModule viewModel = AbstractModule.getModule(ViewModelModule.ID);
        if (viewModel != null && viewModel.isEnabled() && viewModel.boolValue("hideHand", false)) {
            ci.cancel();
        }
    }

    /** View Model and Dropped Item Tweaks: move and scale the first-person held item before it is drawn. */
    @Inject(
        method = "renderItemInFirstPerson",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemRenderer;renderItem(Lnet/minecraft/entity/EntityLivingBase;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/renderer/block/model/ItemCameraTransforms$TransformType;)V",
            shift = At.Shift.BEFORE
        ),
        require = 1
    )
    private void aether$heldItemSize(float partialTicks, CallbackInfo ci) {
        AbstractModule viewModel = AbstractModule.getModule(ViewModelModule.ID);
        float scale = ItemTweaks.heldScale();
        if (viewModel != null && viewModel.isEnabled()) {
            float x = viewModel.intValue("handX", 0) / 100.0F;
            float y = viewModel.intValue("handY", 0) / 100.0F;
            float z = viewModel.intValue("handZ", 0) / 100.0F;
            if (x != 0.0F || y != 0.0F || z != 0.0F) {
                GlStateManager.translate(x, y, z);
            }
            scale *= viewModel.intValue("handScale", 100) / 100.0F;
        }
        if (scale != 1.0F) {
            GlStateManager.scale(scale, scale, scale);
        }
    }

    /** Low Fire: skip the fire overlay drawn over the first-person view. */
    @Inject(method = "renderFireInFirstPerson", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideFire(float partialTicks, CallbackInfo ci) {
        AbstractModule lowFire = AbstractModule.getModule(LowFireModule.ID);
        if (lowFire != null && lowFire.isEnabled() && lowFire.boolValue("hideFire", true)) {
            ci.cancel();
        }
    }
}
