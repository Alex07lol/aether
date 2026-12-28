package dev.aether.fabric.mixin;

import dev.aether.fabric.performance.ChunkWorkPolicy;
import dev.aether.module.impl.performance.ChunkBudgetModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.chunk.ChunkRenderDispatcher;
import net.minecraft.client.renderer.chunk.RenderChunk;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkRenderDispatcher.class)
public abstract class ChunkDispatchMixin {
    @Inject(method = "updateChunkNow", at = @At("HEAD"), cancellable = true, require = 0)
    private void aether$deferRebuild(RenderChunk chunk, CallbackInfoReturnable<Boolean> result) {
        ChunkWorkPolicy work = ChunkBudgetModule.work();
        if (!work.available()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (!mc.isCallingFromMinecraftThread() || mc.theWorld == null || mc.thePlayer == null) return;
        Entity eye = mc.getRenderViewEntity();
        if (eye == null || eye != mc.thePlayer) return;
        BlockPos pos = chunk.getPosition();
        if (!work.offer(eye.posX, eye.posY + eye.getEyeHeight(), eye.posZ,
                pos.getX(), pos.getY(), pos.getZ())) return;
        // The vanilla dispatcher owns task cancellation, meshes and all GL uploads.
        // On a full queue the original synchronous rebuild must still run.
        if (((ChunkRenderDispatcher)(Object)this).updateChunkLater(chunk)) result.setReturnValue(true);
    }
}
