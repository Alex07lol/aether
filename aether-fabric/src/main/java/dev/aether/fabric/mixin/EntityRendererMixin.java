package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.graphics.BlurRenderer;
import dev.aether.fabric.graphics.UiBlurRenderer;
import dev.aether.fabric.graphics.EdgeSmoothingRenderer;
import dev.aether.fabric.effect.AetherModuleEffects;
import dev.aether.fabric.effect.NameTagRenderer;
import dev.aether.fabric.effect.ChunkBordersRenderer;
import dev.aether.fabric.effect.ClickEffect;
import dev.aether.fabric.effect.FreelookState;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.effect.SmoothFov;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NoHurtCamModule;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.movement.ZoomModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;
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

    @Inject(method = "renderRainSnow(F)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hidePrecipitation(float partialTicks, CallbackInfo ci) {
        AbstractModule sky = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (sky != null && sky.isEnabled() && !sky.boolValue("precipitation", true)) ci.cancel();
    }

    @Inject(method = "setupFog(IF)V", at = @At("RETURN"), require = 1)
    private void aether$hideFog(int startCoords, float partialTicks, CallbackInfo ci) {
        AbstractModule sky = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (sky != null && sky.isEnabled() && !sky.boolValue("fog", true)) {
            GlStateManager.disableFog();
        }
    }

    /** Logged once so a client run shows the hook actually resolved and fired. */
    private static boolean hookLogged;

    /** True after zoom has been on, so turning it off can ease the field of view back. */
    private static boolean aether$zooming;

    /** Saved player rotation while the Freelook camera replaces it for one orientCamera call. */
    private float aether$savedYaw;
    private float aether$savedPitch;
    private float aether$savedPrevYaw;
    private float aether$savedPrevPitch;
    private boolean aether$freelookSwapped;

    /** Keeps the current frame's partial time for the Old Animations first-person swing. */
    @Inject(method = "renderWorldPass", at = @At("HEAD"), require = 1)
    private void aether$capturePartialTicks(int pass, float partialTicks, long finishTimeNano,
                                            CallbackInfo ci) {
        OldAnimations.setPartialTicks(partialTicks);
    }

    /** Name Tag: draw custom overhead labels after entities and before the block damage overlay. */
    @Inject(
        method = "renderWorldPass",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;drawBlockDamageTexture(Lnet/minecraft/client/renderer/Tessellator;Lnet/minecraft/client/renderer/WorldRenderer;Lnet/minecraft/entity/Entity;F)V",
            ordinal = 0,
            shift = At.Shift.BEFORE
        ),
        require = 0
    )
    private void aether$nameTags(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        NameTagRenderer.render(Minecraft.getMinecraft(), partialTicks);
    }

    /**
     * Chunk Borders: draw the chunk grid just before the block damage overlay, after the world
     * and entities are drawn. That call runs every frame; the earlier selection box call runs
     * only under water or while a block is in view, so it is not a safe hook point.
     */
    @Inject(
        method = "renderWorldPass",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/RenderGlobal;drawBlockDamageTexture(Lnet/minecraft/client/renderer/Tessellator;Lnet/minecraft/client/renderer/WorldRenderer;Lnet/minecraft/entity/Entity;F)V",
            ordinal = 0,
            shift = At.Shift.BEFORE
        ),
        require = 0
    )
    private void aether$chunkBorders(int pass, float partialTicks, long finishTimeNano,
                                     CallbackInfo ci) {
        ChunkBordersRenderer.render(Minecraft.getMinecraft(), partialTicks);
    }

    @Inject(method = "hurtCameraEffect", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$noHurtCamera(float partialTicks, CallbackInfo ci) {
        AbstractModule module = AetherModuleEffects.setting(NoHurtCamModule.ID);
        if (module != null && module.isEnabled()) ci.cancel();
    }

    @Inject(method = "getFOVModifier", at = @At("RETURN"), cancellable = true, require = 1)
    private void aether$zoomFov(float partialTicks, boolean useFovSetting,
                                CallbackInfoReturnable<Float> info) {
        AbstractModule module = AetherModuleEffects.setting(ZoomModule.ID);
        if (module == null) {
            return;
        }
        float base = info.getReturnValue();
        boolean on = module.isEnabled() && Minecraft.getMinecraft().thePlayer != null;
        if (!on && !aether$zooming) {
            SmoothFov.snap(base);
            return;
        }
        float zoom = on ? module.intValue("zoomPercent", 30) / 100.0F : 1.0F;
        int easeMs = module.boolValue("smooth", true) ? module.intValue("easeMs", 150) : 0;
        float value = SmoothFov.ease(base * zoom, easeMs);
        if (!on && Math.abs(value - base) < 0.002F) {
            aether$zooming = false;
            SmoothFov.snap(base);
            return;
        }
        if (on) {
            aether$zooming = true;
        }
        info.setReturnValue(value);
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
            Minecraft mc = Minecraft.getMinecraft();
            EdgeSmoothingRenderer.render(mc);
            BlurRenderer.render(mc);
            UiBlurRenderer.render(mc);
        }
    }

    /**
     * Freelook: swap the camera's view rotation to the freelook yaw and pitch for the duration of
     * vanilla's orientCamera call, then restore the player's rotation so the body stays still.
     */
    @Inject(method = "orientCamera", at = @At("HEAD"), require = 0)
    private void aether$freelookCameraStart(float partialTicks, CallbackInfo ci) {
        aether$freelookSwapped = false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || !FreelookState.isActive()) {
            return;
        }
        if (!FreelookState.update(mc)) {
            return;
        }
        Entity view = mc.getRenderViewEntity();
        if (view == null) {
            return;
        }
        aether$savedYaw = view.rotationYaw;
        aether$savedPitch = view.rotationPitch;
        aether$savedPrevYaw = view.prevRotationYaw;
        aether$savedPrevPitch = view.prevRotationPitch;
        view.rotationYaw = FreelookState.cameraYaw() - 180.0F;
        view.prevRotationYaw = view.rotationYaw;
        view.rotationPitch = FreelookState.cameraPitch();
        view.prevRotationPitch = view.rotationPitch;
        aether$freelookSwapped = true;
    }

    @Inject(method = "orientCamera", at = @At("RETURN"), require = 0)
    private void aether$freelookCameraEnd(float partialTicks, CallbackInfo ci) {
        if (!aether$freelookSwapped) {
            return;
        }
        aether$freelookSwapped = false;
        Minecraft mc = Minecraft.getMinecraft();
        Entity view = mc == null ? null : mc.getRenderViewEntity();
        if (view == null) {
            return;
        }
        view.rotationYaw = aether$savedYaw;
        view.rotationPitch = aether$savedPitch;
        view.prevRotationYaw = aether$savedPrevYaw;
        view.prevRotationPitch = aether$savedPrevPitch;
    }

    /** Click Effect: draw rings on top of an open GUI screen after the screen finishes drawing. */
    @Inject(
        method = "updateCameraAndRender",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiScreen;drawScreen(IIF)V",
            ordinal = 0,
            shift = At.Shift.AFTER
        ),
        require = 1
    )
    private void aether$screenClickEffect(float partialTicks, long finishTimeNano, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.currentScreen != null) {
            // Custom screens can leave a scissor box or their own projection behind; restore the
            // normal GUI state so the rings land on the pointer and draw above the screen.
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            mc.entityRenderer.setupOverlayRendering();
            ClickEffect.render(mc, new ScaledResolution(mc));
        }
    }
}
