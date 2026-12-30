package dev.aether.fabric.mixin;

import dev.aether.fabric.studio.autoclip.AutoClipService;
import dev.aether.fabric.service.CombatSessionTracker;
import dev.aether.module.AbstractModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.entity.Entity;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S19PacketEntityStatus;
import net.minecraft.network.play.server.S40PacketDisconnect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Event-driven server packet hooks for AutoClip verification and combat correlation. */
@Mixin(NetHandlerPlayClient.class)
public abstract class NetHandlerPlayClientMixin {

    @Shadow private Minecraft gameController;

    @Inject(method = "handleEntityStatus", at = @At("RETURN"), require = 0)
    private void aether$entityStatus(S19PacketEntityStatus packetIn, CallbackInfo ci) {
        if (gameController == null || gameController.theWorld == null || packetIn == null) return;
        Entity target = packetIn.getEntity(gameController.theWorld);
        if (target != null) {
            if (packetIn.getOpCode() == 2 && target != gameController.thePlayer) {
                AbstractModule combo = AbstractModule.getModule("hud_combo");
                CombatSessionTracker.hurt(target.getEntityId(), target.getName(), System.currentTimeMillis(),
                    combo == null ? 2000 : combo.intValue("resetMillis", 2000));
            }
            AutoClipService.instance().onEntityStatus(target.getEntityId(), packetIn.getOpCode());
        }
    }

    @Inject(method = "handleChat", at = @At("RETURN"), require = 0)
    private void aether$serverChat(S02PacketChat packetIn, CallbackInfo ci) {
        if (packetIn == null || packetIn.getChatComponent() == null) return;
        if (packetIn.getType() != 2 && gameController.thePlayer != null) {
            CombatSessionTracker.killMessage(net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(
                packetIn.getChatComponent().getUnformattedText()), gameController.thePlayer.getName(), System.currentTimeMillis());
        }
        AutoClipService.instance().onChatMessage(
            packetIn.getChatComponent().getFormattedText(), packetIn.getType());
    }

    @Inject(method = "handleRespawn", at = @At("RETURN"), require = 0)
    private void aether$respawn(S07PacketRespawn packetIn, CallbackInfo ci) {
        CombatSessionTracker.clearContacts();
        AutoClipService.instance().onWorldOrConnectionChange();
    }

    @Inject(method = "handleDisconnect", at = @At("RETURN"), require = 0)
    private void aether$disconnect(S40PacketDisconnect packetIn, CallbackInfo ci) {
        CombatSessionTracker.clearContacts();
        AutoClipService.instance().onWorldOrConnectionChange();
    }
}
