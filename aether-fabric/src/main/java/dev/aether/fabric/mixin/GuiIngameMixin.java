package dev.aether.fabric.mixin;

import dev.aether.fabric.ui.AetherHud;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngame;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Draws Aether's HUD after the vanilla overlay (hotbar, chat, scoreboard) has been drawn. */
@Mixin(GuiIngame.class)
public abstract class GuiIngameMixin {

    @Inject(method = "renderGameOverlay", at = @At("RETURN"), require = 0)
    private void aether$hud(float partialTicks, CallbackInfo ci) {
        AetherHud.render(Minecraft.getMinecraft());
    }
}
