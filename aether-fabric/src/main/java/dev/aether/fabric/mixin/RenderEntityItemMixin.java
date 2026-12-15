package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.ItemPhysics;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.entity.RenderEntityItem;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Item Physics: changes the placement and rotation of a dropped item inside
 * {@code RenderEntityItem.m_34765557} (the helper that translates and rotates before drawing).
 * <p>
 * The first translate is moved to a fixed height instead of the vanilla hover bob, and the
 * vanilla wobble rotation is replaced: non-block items get a -90 degree X turn so they lie flat,
 * and both kinds spin around Y by the module angle. When the module is off the original calls
 * run unchanged.
 */
@Mixin(RenderEntityItem.class)
public abstract class RenderEntityItemMixin {

    @Unique private EntityItem aether$item;
    @Unique private double aether$baseY;

    @Inject(method = "m_34765557", at = @At("HEAD"), require = 1)
    private void aether$capture(EntityItem item, double x, double y, double z, float partialTicks,
                                IBakedModel model, CallbackInfoReturnable<Integer> cir) {
        aether$item = item;
        aether$baseY = y;
    }

    @Redirect(
        method = "m_34765557",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;translate(FFF)V", ordinal = 0),
        require = 1
    )
    private void aether$layout(float x, float y, float z) {
        if (ItemPhysics.active() && aether$item != null) {
            boolean block = aether$isBlock(aether$item);
            GlStateManager.translate(x, (float) aether$baseY + (block ? 0.15F : 0.02F), z);
            return;
        }
        GlStateManager.translate(x, y, z);
    }

    @Redirect(
        method = "m_34765557",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GlStateManager;rotate(FFFF)V", ordinal = 0),
        require = 1
    )
    private void aether$spin(float angle, float x, float y, float z) {
        if (ItemPhysics.active() && aether$item != null) {
            if (!aether$isBlock(aether$item)) {
                GlStateManager.rotate(-90.0F, 1.0F, 0.0F, 0.0F);
            }
            GlStateManager.rotate(ItemPhysics.spinAngle(), 0.0F, 1.0F, 0.0F);
            return;
        }
        GlStateManager.rotate(angle, x, y, z);
    }

    @Unique
    private static boolean aether$isBlock(EntityItem item) {
        ItemStack stack = item.getEntityItem();
        return stack != null && stack.getItem() != null && Block.getBlockFromItem(stack.getItem()) != null;
    }
}
