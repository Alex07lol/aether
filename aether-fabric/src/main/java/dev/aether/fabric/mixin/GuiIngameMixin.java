package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.OldAnimations;
import dev.aether.fabric.ui.AetherHud;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CustomCrosshairModule;
import dev.aether.module.impl.interface_.InterfaceVisibilityModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.entity.player.EntityPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Draws Aether's HUD after the vanilla overlay (hotbar, chat, scoreboard) has been drawn. */
@Mixin(GuiIngame.class)
public abstract class GuiIngameMixin {

    @Inject(method = "renderScoreboard", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideScoreboard(CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(InterfaceVisibilityModule.SCOREBOARD_ID);
        if (module != null && module.isEnabled()) ci.cancel();
    }

    @Inject(method = "renderBossHealth", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideBossbar(CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(InterfaceVisibilityModule.BOSSBAR_ID);
        if (module != null && module.isEnabled()) ci.cancel();
    }

    @Inject(method = "showCrosshair", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$replaceCrosshair(CallbackInfoReturnable<Boolean> info) {
        if (Minecraft.getMinecraft().currentScreen instanceof dev.aether.fabric.ui.QuickMenu
            || Minecraft.getMinecraft().currentScreen instanceof dev.aether.fabric.ui.GuiAetherCosmetics) {
            info.setReturnValue(false);
            return;
        }
        AbstractModule module = AbstractModule.getModule(CustomCrosshairModule.ID);
        if (module != null && module.isEnabled()) {
            info.setReturnValue(false);
        }
    }

    /** Old Animations: hide the hearts during the 1.7 flash part of the damage cooldown. */
    @Redirect(
        method = "renderPlayerStats",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/player/EntityPlayer;getHealth()F"),
        require = 1
    )
    private float aether$healthFlash(EntityPlayer player) {
        return OldAnimations.shouldBlink(player) ? 0.0F : player.getHealth();
    }

    @Inject(method = "renderGameOverlay", at = @At("RETURN"), require = 0)
    private void aether$hud(float partialTicks, CallbackInfo ci) {
        Minecraft mc = Minecraft.getMinecraft();
        AetherHud.render(mc);
        if (dev.aether.fabric.performance.PerfDiagnostics.isEnabled()
            && mc != null && mc.theWorld != null && mc.fontRendererObj != null
            && mc.currentScreen == null && !mc.gameSettings.showDebugInfo) {
            String line = dev.aether.fabric.performance.PerfDiagnostics.summaryLine();
            String[] parts = line.split(" \\| ");
            if (parts.length == 4) {
                String l1 = parts[0];
                String l2 = parts[1] + " | " + parts[2];
                String l3 = parts[3];
                int w = Math.max(mc.fontRendererObj.getStringWidth(l1),
                    Math.max(mc.fontRendererObj.getStringWidth(l2),
                        mc.fontRendererObj.getStringWidth(l3)));
                net.minecraft.client.gui.Gui.drawRect(3, 3, 9 + w, 35, 0x90101216);
                mc.fontRendererObj.drawStringWithShadow(l1, 6, 5, 0xFFF0F2F5);
                mc.fontRendererObj.drawStringWithShadow(l2, 6, 15, 0xFF9298A5);
                mc.fontRendererObj.drawStringWithShadow(l3, 6, 25, 0xFF9298A5);
            } else {
                int w = mc.fontRendererObj.getStringWidth(line);
                net.minecraft.client.gui.Gui.drawRect(3, 3, 9 + w, 15, 0x90101216);
                mc.fontRendererObj.drawStringWithShadow(line, 6, 5, 0xFFF0F2F5);
            }
        }
    }
}
