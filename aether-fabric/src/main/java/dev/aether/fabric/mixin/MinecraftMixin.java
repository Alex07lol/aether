package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.Bench;
import dev.aether.fabric.effect.CpsCounter;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.effect.ZoomScroll;
import dev.aether.fabric.performance.PerfDiagnostics;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.FpsOptimizerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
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
        Bench.tick();
    }

    @Inject(method = "runGameLoop", at = @At("RETURN"), require = 0)
    private void aether$recordFrameDiagnostics(CallbackInfo ci) {
        PerfDiagnostics.recordFrame();
        dev.aether.module.impl.hud.TelemetryHudModule.recordFrameSample();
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
}
