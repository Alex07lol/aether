package dev.aether.fabric.mixin;

import dev.aether.fabric.graphics.TerrainDetails;
import net.minecraft.util.BlockPos;
import net.minecraft.world.ChunkCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ChunkCache.class)
public abstract class MovingLightMixin {
    @ModifyVariable(method="getCombinedLight",at=@At("HEAD"),argsOnly=true,require=1)
    private int aether$minimumLight(int light,BlockPos pos,int original) {
        return TerrainDetails.light(pos,light);
    }
}
