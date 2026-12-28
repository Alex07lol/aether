package dev.aether.fabric.mixin;

import dev.aether.fabric.performance.ModelMemory;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.util.IRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelManager.class)
public abstract class ModelManagerMixin {
    @Shadow private IRegistry<ModelResourceLocation, IBakedModel> modelRegistry;

    @Inject(method = "onResourceManagerReload", at = @At("TAIL"), require = 1)
    private void aether$shareQuadData(IResourceManager resources, CallbackInfo ci) {
        ModelMemory.deduplicate(modelRegistry);
        dev.aether.fabric.performance.TerrainMesher.invalidate();
        dev.aether.fabric.graphics.PackSky.reload(resources);
        dev.aether.fabric.graphics.ExternalShader.reload();
    }
}
