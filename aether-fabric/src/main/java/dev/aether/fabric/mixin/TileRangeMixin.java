package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.AdaptiveModule;
import dev.aether.module.impl.performance.EntityCullingModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.entity.Entity;
import net.minecraft.tileentity.TileEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TileEntityRendererDispatcher.class)
public abstract class TileRangeMixin {
    @Unique private static AbstractModule aether$entityCull;

    @Inject(method = "renderTileEntity(Lnet/minecraft/tileentity/TileEntity;FI)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$range(TileEntity tile, float partial, int destroyStage, CallbackInfo ci) {
        if (tile == null || destroyStage >= 0) return;
        int range = AdaptiveModule.tileRange();
        if (range == 0) {
            if (aether$entityCull == null) aether$entityCull = AbstractModule.getModule(EntityCullingModule.ID);
            if (aether$entityCull != null && aether$entityCull.isEnabled()) {
                range = 48;
            }
        }
        if (range == 0) return;
        // Only local decoration. Never drop beams, portals, moving blocks or global renderers.
        if (!(tile instanceof net.minecraft.tileentity.TileEntityChest
                || tile instanceof net.minecraft.tileentity.TileEntitySign
                || tile instanceof net.minecraft.tileentity.TileEntitySkull
                || tile instanceof net.minecraft.tileentity.TileEntityBanner)) return;
        Entity eye = Minecraft.getMinecraft().getRenderViewEntity();
        if (eye != null && tile.getDistanceSq(eye.posX, eye.posY, eye.posZ) > (double) range * range) ci.cancel();
    }
}
