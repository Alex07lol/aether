package dev.aether.fabric.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla 1.8.9 treats both nonzero AO modes as enabled. Minimum halves the corner contrast. */
@Mixin(targets="net.minecraft.client.renderer.BlockModelRenderer$AmbientOcclusionFace")
public abstract class AmbientLightMixin {
    @Shadow @Final private float[] vertexColorMultiplier;

    @Inject(method="updateVertexBrightness",at=@At("RETURN"),require=1)
    private void aether$lighten(CallbackInfo ci) {
        if (Minecraft.getMinecraft().gameSettings.ambientOcclusion==1) {
            for (int i=0;i<4;i++) vertexColorMultiplier[i]=0.5f+0.5f*vertexColorMultiplier[i];
        }
    }
}
