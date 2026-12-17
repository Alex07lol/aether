package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.Bench;
import dev.aether.fabric.effect.ClickEffect;
import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.effect.ZoomScroll;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerControllerMP;
import org.lwjgl.input.Mouse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Publishes the module settings to the renderer once per client tick, so toggling motion blur or
 * moving the strength slider takes effect on the next frame. Also carries the Old Animations
 * click hooks: Always Swing and Block Hitting.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    @Shadow private int leftClickCounter;

    private static boolean tickLogged;

    @Inject(method = "runTick", at = @At("RETURN"), require = 0)
    private void aether$syncSettings(CallbackInfo ci) {
        if (!tickLogged) {
            tickLogged = true;
            System.out.println("[Aether] MinecraftMixin hook fired (runTick RETURN)");
        }
        AetherFabricClient.onClientTick(Minecraft.getMinecraft());
        Bench.tick();
    }

    /** Old Animations: Always Swing starts a client-side swing before vanilla decides. */
    @Inject(method = "clickMouse", at = @At("HEAD"), require = 1)
    private void aether$oldAnimationsClick(CallbackInfo ci) {
        OldAnimations.onClickMouse((Minecraft) (Object) this);
        ClickEffect.leftClick();
    }

    /** Click Effect: show a ring on right click (and on the first call of a held use). */
    @Inject(method = "rightClickMouse", at = @At("HEAD"), require = 1)
    private void aether$clickEffectRight(CallbackInfo ci) {
        ClickEffect.rightClick();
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
