package dev.aether.fabric.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets="yt.ren.astatine.shaderpack.Shaderpacks",remap=false)
public abstract class TerrainLightMixin {
    @Inject(method="ambientOcclusionLevel", at=@At("RETURN"), cancellable=true, remap=false)
    private static void aether$minimum(CallbackInfoReturnable<Float> result) {
        if (Minecraft.getMinecraft().gameSettings.ambientOcclusion==1)
            result.setReturnValue(result.getReturnValueF()*0.5f);
    }
}
