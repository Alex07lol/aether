package yt.ren.astatine.mixin.model;

import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.HumanoidModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import yt.ren.astatine.render.geometry.SkinnedPart;

@Mixin(HumanoidModel.class)
public abstract class HumanoidSkinMixin {
    @Shadow public ModelPart leftArm, rightArm, leftLeg, rightLeg;

    @Inject(method = "render", at = @At("HEAD"), require = 1)
    private void astatine$limbs(CallbackInfo ci) {
        if (leftArm != null) ((SkinnedPart) leftArm).astatine$markLimb();
        if (rightArm != null) ((SkinnedPart) rightArm).astatine$markLimb();
        if (leftLeg != null) ((SkinnedPart) leftLeg).astatine$markLimb();
        if (rightLeg != null) ((SkinnedPart) rightLeg).astatine$markLimb();
    }
}
