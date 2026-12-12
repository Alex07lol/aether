package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.graphics.BlurRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The real 1.8.9 render hook: after the world and the first-person hand have been drawn, and
 * before vanilla starts the GUI section of the frame. This is exactly where a post-processing
 * pass can work - the framebuffer is complete and the HUD has not been drawn over it yet.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {

    /** Logged once so a client run shows the hook actually resolved and fired. */
    private static boolean hookLogged;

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
