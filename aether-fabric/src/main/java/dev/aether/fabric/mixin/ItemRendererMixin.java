package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.ItemTweaks;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.LowFireModule;
import dev.aether.module.impl.graphics.ViewModelModule;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.ItemRenderer;
import net.minecraft.client.renderer.block.model.ItemCameraTransforms;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.item.ItemFishingRod;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Old Animations: while a use item (blocking with a sword, eating, drinking) owns the first-person
 * hand pose, vanilla passes a swing progress of 0 to {@code transformFirstPersonItem}, so the arm
 * swing that Block Hitting starts never shows. This replaces that swing argument with the
 * player's real swing progress while Block Hitting is on and an item is in use. It also carries
 * the 1.7 bow draw curve and the 1.7 held fishing rod pose.
 */
@Mixin(ItemRenderer.class)
public abstract class ItemRendererMixin {

    /** True while a Rod Pose matrix has been pushed for the current renderItem call. */
    private boolean aether$rodPushed;

    @Shadow
    private void doBowTransformations(float partialTicks, AbstractClientPlayer player) {
        throw new AssertionError();
    }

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

    /** Old Animations: use the 1.7 bow draw curve through the vanilla bow pose. */
    @Redirect(
        method = "renderItemInFirstPerson",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemRenderer;doBowTransformations(FLnet/minecraft/client/entity/AbstractClientPlayer;)V"
        ),
        require = 1
    )
    private void aether$bowAnimation(ItemRenderer renderer, float partialTicks,
                                     AbstractClientPlayer player) {
        if (OldAnimations.bowAnimation()) {
            partialTicks = OldAnimations.legacyBowPartialTicks(player, partialTicks);
        }
        doBowTransformations(partialTicks, player);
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
            float roll = viewModel.intValue("roll", 0);
            int extra = viewModel.intValue("swingRoll", 0);
            if (extra != 0 && net.minecraft.client.Minecraft.getMinecraft().thePlayer != null) {
                float swing = net.minecraft.client.Minecraft.getMinecraft().thePlayer.getSwingProgress(partialTicks);
                roll += extra * (float) Math.sin(Math.PI * swing);
            }
            if (roll != 0) GlStateManager.rotate(roll, 0, 0, 1);
            scale *= viewModel.intValue("handScale", 100) / 100.0F;
        }
        if (scale != 1.0F) {
            GlStateManager.scale(scale, scale, scale);
        }
    }

    /** Old Animations: hold a casting fishing rod closer to the camera in first person. */
    @Inject(method = "renderItem", at = @At("HEAD"), require = 1)
    private void aether$rodPoseStart(EntityLivingBase entity, ItemStack stack,
                                     ItemCameraTransforms.TransformType transformType,
                                     CallbackInfo ci) {
        aether$rodPushed = OldAnimations.rodAnimation()
            && transformType == ItemCameraTransforms.TransformType.FIRST_PERSON
            && stack != null && stack.getItem() instanceof ItemFishingRod;
        if (aether$rodPushed) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(0.08F, -0.027F, -0.33F);
            GlStateManager.scale(0.93F, 1.0F, 1.0F);
        }
    }

    @Inject(method = "renderItem", at = @At("RETURN"), require = 1)
    private void aether$rodPoseEnd(EntityLivingBase entity, ItemStack stack,
                                   ItemCameraTransforms.TransformType transformType,
                                   CallbackInfo ci) {
        if (aether$rodPushed) {
            aether$rodPushed = false;
            GlStateManager.popMatrix();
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
