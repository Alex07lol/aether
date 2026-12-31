package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.Bench;
import dev.aether.fabric.ui.StartupSplash;
import dev.aether.fabric.effect.CpsCounter;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.effect.ZoomScroll;
import dev.aether.fabric.performance.PerfDiagnostics;
import dev.aether.fabric.ui.GuiAetherVideoSettings;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.FastRenderModule;
import dev.aether.module.impl.performance.FpsOptimizerModule;
import dev.aether.module.impl.performance.SmoothFpsModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.GL11;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Publishes the module settings to the renderer once per client tick, so toggling motion blur or
 * moving the strength slider takes effect on the next frame. Also carries the Old Animations
 * click hooks: Always Swing and Block Hitting.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Shadow private int leftClickCounter;

    private static boolean tickLogged;
    private static Boolean lastFastRender;
    private static AbstractModule cachedFastRender;
    private static AbstractModule cachedSmoothFps;

    @ModifyVariable(method = "displayGuiScreen", at = @At("HEAD"), argsOnly = true, require = 0)
    private GuiScreen aether$replaceVideoSettings(GuiScreen screen) {
        if (screen instanceof GuiVideoSettings) {
            return new GuiAetherVideoSettings(Minecraft.getMinecraft().currentScreen);
        }
        return screen;
    }

    @Inject(method = "startGame", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Minecraft;createDisplay()V"), require = 0)
    private void aether$splashDisplay(CallbackInfo ci) {
        StartupSplash.advance(StartupSplash.Stage.DISPLAY);
    }

    @Inject(method = "startGame", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/Minecraft;refreshResources()V"), require = 0)
    private void aether$splashResources(CallbackInfo ci) {
        StartupSplash.advance(StartupSplash.Stage.RESOURCES);
    }

    @Inject(method = "startGame", at = @At(value = "NEW",
        target = "Lnet/minecraft/client/renderer/texture/TextureMap;"), require = 0)
    private void aether$splashTextures(CallbackInfo ci) {
        StartupSplash.advance(StartupSplash.Stage.TEXTURES);
    }

    @Inject(method = "startGame", at = @At(value = "NEW",
        target = "Lnet/minecraft/client/resources/model/ModelManager;"), require = 0)
    private void aether$splashModels(CallbackInfo ci) {
        StartupSplash.advance(StartupSplash.Stage.MODELS);
    }

    @Inject(method = "startGame", at = @At(value = "NEW",
        target = "Lnet/minecraft/client/gui/GuiIngame;"), require = 0)
    private void aether$splashInterface(CallbackInfo ci) {
        StartupSplash.advance(StartupSplash.Stage.INTERFACE);
    }

    @Inject(method = "startGame", at = @At("RETURN"), require = 0)
    private void aether$splashReady(CallbackInfo ci) { StartupSplash.ready(); }

    @Inject(method = "displayCrashReport", at = @At("HEAD"), require = 0)
    private void aether$splashCrash(CallbackInfo ci) { StartupSplash.stop(); }

    @Inject(method = "<init>", at = @At("RETURN"), require = 1)
    private void aether$receiveSession(CallbackInfo ci) {
        dev.aether.fabric.account.AetherAccounts.receiveLauncherSession((Minecraft) (Object) this);
    }

    @Inject(method = "runTick", at = @At("RETURN"), require = 0)
    private void aether$syncSettings(CallbackInfo ci) {
        if (!tickLogged) {
            tickLogged = true;
            System.out.println("[Aether] MinecraftMixin hook fired (runTick RETURN)");
        }
        CpsCounter.pollButtons();
        AetherFabricClient.onClientTick(Minecraft.getMinecraft());
        dev.aether.fabric.graphics.VulkanControls.tick();
        Bench.tick();
    }

    @Inject(method = "shutdownMinecraftApplet", at = @At("HEAD"), require = 0)
    private void aether$releaseScaledWorld(CallbackInfo ci) {
        StartupSplash.stop();
        dev.aether.fabric.graphics.VulkanControls.shutdown();
        dev.aether.fabric.performance.ItemOcclusion.release();
        dev.aether.fabric.graphics.WorldScaleRenderer.shutdown();
    }

    @Inject(method = "runGameLoop", at = @At("HEAD"), require = 0)
    private void aether$beginChunkFrame(CallbackInfo ci) {
        dev.aether.module.impl.performance.ChunkBudgetModule.beginFrame();
    }

    @Inject(method = "runGameLoop", at = @At("RETURN"), require = 0)
    private void aether$recordFrameDiagnostics(CallbackInfo ci) {
        StartupSplash.firstFrame();
        dev.aether.module.impl.performance.AdaptiveModule.frame(Minecraft.getMinecraft());
        dev.aether.fabric.graphics.VulkanControls.frame(Minecraft.getMinecraft());
        Bench.frame();
        PerfDiagnostics.recordFrame();
        dev.aether.module.impl.hud.TelemetryHudModule.recordFrameSample();
        AbstractModule fastRender = cachedFastRender;
        if (fastRender == null) fastRender = cachedFastRender = AbstractModule.getModule(FastRenderModule.ID);
        boolean frOn = fastRender != null && fastRender.isEnabled();
        if (lastFastRender == null || lastFastRender.booleanValue() != frOn) {
            lastFastRender = Boolean.valueOf(frOn);
            int hint = frOn ? GL11.GL_FASTEST : GL11.GL_DONT_CARE;
            GL11.glHint(GL11.GL_PERSPECTIVE_CORRECTION_HINT, hint);
            GL11.glHint(org.lwjgl.opengl.GL14.GL_GENERATE_MIPMAP_HINT, hint);
        }
        AbstractModule smooth = cachedSmoothFps;
        if (smooth == null) smooth = cachedSmoothFps = AbstractModule.getModule(SmoothFpsModule.ID);
        if (smooth != null && smooth.isEnabled()
            && !dev.aether.fabric.studio.StudioExporter.instance().isExporting()) {
            GL11.glFlush();
        }
    }

    @Inject(method = "getLimitFramerate", at = @At("RETURN"), cancellable = true, require = 0)
    private void aether$capUnfocusedFps(CallbackInfoReturnable<Integer> cir) {
        Minecraft mc = Minecraft.getMinecraft();
        if (Display.isActive()) {
            if (mc.theWorld == null && mc.currentScreen != null && mc.gameSettings != null
                    && cir.getReturnValueI() < mc.gameSettings.limitFramerate) {
                cir.setReturnValue(mc.gameSettings.limitFramerate);
            }
            return;
        }
        AbstractModule opt = AbstractModule.getModule(FpsOptimizerModule.ID);
        if (opt != null && opt.isEnabled() && opt.boolValue("unfocusedFpsCap", false)) {
            int cap = Math.max(10, opt.intValue("unfocusedFps", 30));
            if (cir.getReturnValueI() > cap) {
                cir.setReturnValue(cap);
            }
        }
    }

    /** Old Animations: Always Swing starts a client-side swing before vanilla decides. */
    @Inject(method = "clickMouse", at = @At("HEAD"), require = 1)
    private void aether$oldAnimationsClick(CallbackInfo ci) {
        CpsCounter.leftClick();
        OldAnimations.onClickMouse((Minecraft) (Object) this);
    }

    /** CPS counter: right click fires repeatedly while held, so count the press edge only. */
    @Inject(method = "rightClickMouse", at = @At("HEAD"), require = 1)
    private void aether$cpsRightClick(CallbackInfo ci) {
        CpsCounter.rightClick();
    }

    /** Old Animations: keep swinging while attack is held on a block with an item in use. */
    @Inject(method = "sendClickBlockToController", at = @At("HEAD"), require = 1)
    private void aether$oldAnimationsBlockHit(boolean holdingAttack, CallbackInfo ci) {
        OldAnimations.onSendClickBlockToController((Minecraft) (Object) this, holdingAttack,
            leftClickCounter);
    }

    /** Zoom: the mouse wheel changes the Zoom Level while zoomed and does not change hotbar slots. */
    @Redirect(
        method = "runTick",
        at = @At(value = "INVOKE", target = "Lorg/lwjgl/input/Mouse;getEventDWheel()I"),
        require = 1
    )
    private int aether$zoomScroll() {
        int wheel = Mouse.getEventDWheel();
        return ZoomScroll.onWheel(wheel) ? 0 : wheel;
    }

    /** Old Animations: Block Hitting lets a right click use the item while a block is being hit. */
    @Redirect(method = "rightClickMouse", require = 1,
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/PlayerControllerMP;getIsHittingBlock()Z"))
    private boolean aether$oldAnimationsUseWhileMining(PlayerControllerMP controller) {
        return OldAnimations.allowUseWhileMining(controller.getIsHittingBlock());
    }

    @org.spongepowered.asm.mixin.injection.Redirect(method="updateDisplayMode",at=@At(value="INVOKE",
        target="Lorg/lwjgl/opengl/Display;setDisplayMode(Lorg/lwjgl/opengl/DisplayMode;)V",remap=false),require=1)
    private void aether$fullscreen(org.lwjgl.opengl.DisplayMode desktop) throws org.lwjgl.LWJGLException {
        net.minecraft.client.settings.GameSettings g=((Minecraft)(Object)this).gameSettings;
        org.lwjgl.opengl.Display.setDisplayMode(g==null || g.overrideWidth<=0 ? desktop :
            dev.aether.fabric.ui.VideoModes.match(g.overrideWidth,g.overrideHeight,desktop));
    }
}
