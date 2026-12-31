package dev.aether.fabric.mixin;

import static dev.aether.fabric.graphics.VideoProfile.Option.*;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(net.minecraft.block.BlockLeaves.class)
public abstract class TreeQualityMixin {
    @ModifyVariable(method="setGraphicsLevel", at=@At("HEAD"),argsOnly=true,require=1)
    private boolean aether$trees(boolean fancy) {
        int mode=TREES.get();
        return mode==0 ? fancy : mode>=2;
    }
}
