package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.movement.BlockOverlayModule;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * World-render hooks for two graphics modules: the block overlay colour and the star toggle.
 */
@Mixin(RenderGlobal.class)
public abstract class RenderGlobalMixin {

    /** Replaces the vanilla black outline of the block in view with the module's colour and width. */
    @Inject(method = "drawSelectionBox", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$blockOverlay(EntityPlayer player, MovingObjectPosition target, int pass,
                                     float partialTicks, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(BlockOverlayModule.ID);
        Minecraft mc = Minecraft.getMinecraft();
        if (module == null || !module.isEnabled() || mc.theWorld == null || target == null
            || target.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return;
        }
        BlockPos pos = target.getBlockPos();
        if (pos == null) {
            return;
        }
        IBlockState state = mc.theWorld.getBlockState(pos);
        Block block = state.getBlock();
        block.setBlockBoundsBasedOnState(mc.theWorld, pos);
        AxisAlignedBB box = block.getSelectedBoundingBox(mc.theWorld, pos).expand(0.002D, 0.002D, 0.002D);
        int color = module.intValue("color", 0x8852BEEB);
        GL11.glLineWidth(module.intValue("thickness", 2));
        RenderGlobal.drawOutlinedBoundingBox(box,
            color >> 16 & 255, color >> 8 & 255, color & 255, color >>> 24 & 255);
        GL11.glLineWidth(1.0F);
        ci.cancel();
    }

    /** Skips the star field when the sky module turns stars off. */
    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$stars(WorldRenderer renderer, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (module != null && module.isEnabled() && module.boolValue("enabled", true)
            && !module.boolValue("stars", true)) {
            ci.cancel();
        }
    }
}
