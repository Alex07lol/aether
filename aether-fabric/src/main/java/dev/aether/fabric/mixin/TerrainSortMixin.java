package dev.aether.fabric.mixin;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@org.spongepowered.asm.mixin.Pseudo
@Mixin(targets="yt.ren.astatine.terrain.TerrainRenderer",remap=false)
public abstract class TerrainSortMixin {
    @Inject(method="sortTranslucent",at=@At("HEAD"),cancellable=true,remap=false)
    private static void aether$fastTranslucency(CallbackInfo ci) {
        if (TRANSLUCENT.get()==1) ci.cancel();
    }
}
