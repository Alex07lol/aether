package dev.aether.fabric.mixin;

import dev.aether.fabric.graphics.VideoProfile;
import static dev.aether.fabric.graphics.VideoProfile.Option.*;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.graphics.BlurRenderer;
import dev.aether.fabric.graphics.UiBlurRenderer;
import dev.aether.fabric.graphics.EdgeSmoothingRenderer;
import dev.aether.fabric.effect.AetherModuleEffects;
import dev.aether.fabric.effect.NameTagRenderer;
import dev.aether.fabric.effect.ChunkBordersRenderer;
import dev.aether.fabric.effect.FreelookState;
import dev.aether.fabric.effect.IrisPhaseCompat;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.effect.SmoothFov;
import dev.aether.fabric.effect.WeatherRenderer;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NoHurtCamModule;
import dev.aether.module.impl.graphics.SkyCustomizationModule;
import dev.aether.module.impl.performance.FastWeatherModule;
import dev.aether.module.impl.movement.ZoomModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.Entity;
import net.minecraft.util.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The real 1.8.9 render hook: after the world and the first-person hand have been drawn, and
 * before vanilla starts the GUI section of the frame. This is exactly where a post-processing
 * pass can work - the framebuffer is complete and the HUD has not been drawn over it yet.
 */
@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {

    @Shadow private int rendererUpdateCount;
    @Shadow private float[] rainXCoords;
    @Shadow private float[] rainYCoords;
    @Shadow private java.util.Random random;

    /**
     * Sky Customization hides rain and snow here. Fast Weather replaces the vanilla weather pass
     * with a cached renderer that uses the same vanilla draw calls, so it also runs on Vulkan.
     */
    @Inject(method = "renderRainSnow(F)V", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hidePrecipitation(float partialTicks, CallbackInfo ci) {
        AbstractModule sky = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (WEATHER.get()==1 || (WEATHER.get()==0 && sky != null && sky.isEnabled() && !sky.boolValue("precipitation", true))) {
            IrisPhaseCompat.finishSkippedWeather();
            ci.cancel();
            return;
        }
        AbstractModule weather = AbstractModule.getModule(FastWeatherModule.ID);
        if (weather == null || !weather.isEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.getRenderViewEntity() == null) {
            return;
        }
        if (UiProbe.HOOKS) UiProbe.hit("weather hook");
        Object previousPhase = IrisPhaseCompat.beginWeather();
        try {
            WeatherRenderer.render(mc, mc.getRenderViewEntity(), mc.theWorld,
                Tessellator.getInstance(), Tessellator.getInstance().getWorldRenderer(),
                rendererUpdateCount, rainXCoords, rainYCoords, random, partialTicks,
                mc.theWorld.getRainStrength(partialTicks), weather.intValue("refreshMs", 500));
        } finally {
            IrisPhaseCompat.endWeather(previousPhase);
        }
        ci.cancel();
    }

    /** Freelook: fog sunrise/sunset color follows the camera look, not the frozen player look. */
    @Redirect(
        method = "updateFogColor",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;getLook(F)Lnet/minecraft/util/Vec3;"),
        require = 1
    )
    private Vec3 aether$freelookFogLook(Entity entity, float partialTicks) {
        if (FreelookState.isActive()) {
            return FreelookState.lookVector();
        }
        return entity.getLook(partialTicks);
    }

    @Inject(method = "setupFog(IF)V", at = @At("RETURN"), require = 1)
    private void aether$hideFog(int startCoords, float partialTicks, CallbackInfo ci) {
        AbstractModule sky = AbstractModule.getModule(SkyCustomizationModule.ID);
        if (FOG.get()==0 || (FOG.get()==3 && sky != null && sky.isEnabled() && !sky.boolValue("fog", true))) {
            GlStateManager.disableFog();
        } else if (FOG.get()==1 && startCoords>=0) {
            Minecraft game=Minecraft.getMinecraft();
            net.minecraft.entity.Entity view=game.getRenderViewEntity();
            if (view != null && game.thePlayer != null && !view.isInsideOfMaterial(net.minecraft.block.material.Material.water)
                    && !view.isInsideOfMaterial(net.minecraft.block.material.Material.lava)
                    && !game.thePlayer.isPotionActive(net.minecraft.potion.Potion.blindness)) {
                GlStateManager.setFogStart(game.gameSettings.renderDistanceChunks*14.0F);
            }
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
    @Inject(method = "renderWorldPass", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GlStateManager;viewport(IIII)V",
            ordinal = 0, shift = At.Shift.AFTER), require = 0)
    private void aether$beginScaledWorld(int pass, float partialTicks, long deadline, CallbackInfo ci) {
        dev.aether.fabric.graphics.WorldScaleRenderer.begin(pass);
    }

    @Inject(method = "renderWorldPass", at = @At(value = "CONSTANT", args = "intValue=256"), require = 0)
    private void aether$beforeHandDepthClear(int pass, float partialTicks, long deadline, CallbackInfo ci) {
        dev.aether.fabric.graphics.WorldScaleRenderer.beforeHand(partialTicks);
    }

    @Inject(method = "renderWorldPass", at = @At("RETURN"), require = 1)
    private void aether$finishScaledWorld(int pass, float partialTicks, long deadline, CallbackInfo ci) {
        dev.aether.fabric.graphics.WorldScaleRenderer.beforeHand(partialTicks);
        dev.aether.fabric.graphics.WorldScaleRenderer.end();
    }

    @Inject(method = "renderWorldPass", at = @At("HEAD"), require = 1)
    private void aether$capturePartialTicks(int pass, float partialTicks, long finishTimeNano,
                                            CallbackInfo ci) {
        OldAnimations.setPartialTicks(partialTicks);
        NameTagRenderer.beginFrame();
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
        if (!useFovSetting) {
            return;
        }
        AbstractModule module = AetherModuleEffects.setting(ZoomModule.ID);
        if (module == null) {
            return;
        }
        float base = info.getReturnValue();
        Minecraft mc = Minecraft.getMinecraft();
        boolean on = mc.thePlayer != null && ZoomModule.isHoldingKey(mc, module);
        if (!on && !aether$zooming) {
            SmoothFov.snap(base);
            return;
        }
        float zoom = on ? module.intValue("zoomPercent", 55) / 100.0F : 1.0F;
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
        Minecraft mc = Minecraft.getMinecraft();
        EdgeSmoothingRenderer.render(mc);
        BlurRenderer.render(mc);
        UiBlurRenderer.render(mc);
    }

    /**
     * Freelook: swap the camera's view rotation to the freelook yaw and pitch for the duration of
     * vanilla's orientCamera call, then restore the player's rotation so the body stays still.
     */
    @Inject(method = "orientCamera", at = @At("HEAD"), require = 0)
    private void aether$freelookCameraStart(float partialTicks, CallbackInfo ci) {
        aether$freelookSwapped = false;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        Entity view = mc.getRenderViewEntity();
        if (view == null) return;
        if (dev.aether.fabric.studio.replay.DeterministicReplayEngine.instance().isReplaySessionActive()) {
            dev.aether.fabric.studio.CameraPathMath.Keyframe cam =
                dev.aether.fabric.studio.ReplayPlayer.instance().currentCamera();
            if (cam != null) {
                aether$savedYaw = view.rotationYaw;
                aether$savedPitch = view.rotationPitch;
                aether$savedPrevYaw = view.prevRotationYaw;
                aether$savedPrevPitch = view.prevRotationPitch;
                view.rotationYaw = cam.yaw;
                view.prevRotationYaw = cam.yaw;
                view.rotationPitch = cam.pitch;
                view.prevRotationPitch = cam.pitch;
                aether$freelookSwapped = true;
                return;
            }
        }
        if (!FreelookState.isActive()) {
            return;
        }
        if (!FreelookState.update(mc)) {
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

    @Inject(method = "updateCameraAndRender(FJ)V", at = @At("RETURN"), require = 0)
    private void aether$studioExportFrame(float partialTicks, long nanoTime, CallbackInfo ci) {
        boolean exporting = dev.aether.fabric.studio.StudioExporter.instance().isExporting();
        boolean recVideo = dev.aether.fabric.studio.ReplaySession.instance().isCapturingVideo();
        if (!exporting && !recVideo) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) return;
        if (exporting) {
            dev.aether.fabric.studio.StudioExporter.instance().captureRenderFrame(mc.displayWidth, mc.displayHeight);
        }
        if (recVideo && mc.currentScreen == null) {
            dev.aether.fabric.studio.ReplaySession.instance().captureVideoFrame(mc);
        }
    }

    @Inject(method="addRainParticles",at=@At("HEAD"),cancellable=true,require=1)
    private void aether$rainParticles(CallbackInfo ci) {
        if (WEATHER.get()==1) ci.cancel();
    }

    @Redirect(method={"addRainParticles","renderRainSnow"},at=@At(value="FIELD",
        target="Lnet/minecraft/client/settings/GameSettings;fancyGraphics:Z"),require=2)
    private boolean aether$rainQuality(net.minecraft.client.settings.GameSettings g) {
        return VideoProfile.fancyRain(g.fancyGraphics);
    }
}
