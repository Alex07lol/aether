package dev.aether.fabric.mixin;

import dev.aether.module.impl.performance.RenderRegionsModule;
import net.minecraft.client.renderer.ChunkRenderContainer;
import net.minecraft.client.renderer.RenderList;
import net.minecraft.util.EnumWorldBlockLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Skips empty display-list chunk layers and sorts active chunks into 64x64 region batches. */
@Mixin(RenderList.class)
public abstract class RenderListMixin extends ChunkRenderContainer {

    @Inject(method = "renderChunkLayer(Lnet/minecraft/util/EnumWorldBlockLayer;)V",
        at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$batchRegionChunks(EnumWorldBlockLayer layer, CallbackInfo ci) {
        if (this.renderChunks == null || this.renderChunks.isEmpty()) {
            ci.cancel();
            return;
        }
        RenderRegionsModule.sortChunks(this.renderChunks);
    }
}
