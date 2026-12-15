package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.OldAnimations;
import net.minecraft.client.renderer.ItemRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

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
}
