package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.graphics.BlurRenderer;
import dev.aether.fabric.effect.AetherModuleEffects;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NoHurtCamModule;
import dev.aether.module.impl.movement.ZoomModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The real 1.8.9 render hook: after the world and the first-person hand have been drawn, and
 * before vanilla starts the GUI section of the frame. This is exactly where a post-processing
 * pass can work - the framebuffer is complete and the HUD has not been drawn over it yet.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {

    /** Logged once so a client run shows the hook actually resolved and fired. */
    private static boolean hookLogged;

    /** Keeps the current frame's partial time for the Old Animations first-person swing. */
    @Inject(method = "renderWorldPass", at = @At("HEAD"), require = 1)
    private void aether$capturePartialTicks(int pass, float partialTicks, long finishTimeNano,
                                            CallbackInfo ci) {
        OldAnimations.setPartialTicks(partialTicks);
    }

    @Inject(method = "hurtCameraEffect", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$noHurtCamera(float partialTicks, CallbackInfo ci) {
        AbstractModule module = AetherModuleEffects.setting(NoHurtCamModule.ID);
        if (module != null && module.isEnabled() && module.boolValue("enabled", true)) ci.cancel();
    }

    @Inject(method = "getFOVModifier", at = @At("RETURN"), cancellable = true, require = 1)
    private void aether$zoomFov(float partialTicks, boolean useFovSetting,
                                CallbackInfoReturnable<Float> info) {
        AbstractModule module = AetherModuleEffects.setting(ZoomModule.ID);
        if (module != null && module.isEnabled() && Minecraft.getMinecraft().thePlayer != null) {
            info.setReturnValue(info.getReturnValue() * module.intValue("zoomPercent", 30) / 100.0F);
        }
    }

    @Inject(
        method = "updateCameraAndRender",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/profiler/Profiler;endStartSection(Ljava/lang/String;)V",
            ordinal = 0,
            shift = At.Shift.BEFORE
        ),
        require = 0
    )
    private void aether$motionBlurBeforeGui(float partialTicks, long finishTimeNano, CallbackInfo ci) {
        if (!hookLogged) {
            hookLogged = true;
            System.out.println("[Aether] EntityRendererMixin hook fired (updateCameraAndRender, before GUI)");
        }
        if (AetherFabricClient.isGlRendering()) {
            BlurRenderer.render(Minecraft.getMinecraft());
        }
    }
}
