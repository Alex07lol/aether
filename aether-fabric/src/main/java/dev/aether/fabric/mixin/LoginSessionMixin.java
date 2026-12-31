package dev.aether.fabric.mixin;

import dev.aether.fabric.cosmetic.SharedCapes;
import org.spongepowered.asm.mixin.Unique;
import dev.aether.fabric.account.AetherAccounts;
import dev.aether.fabric.net.NetworkDiagnostics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerLoginClient;
import net.minecraft.network.login.server.S01PacketEncryptionRequest;
import net.minecraft.network.login.server.S02PacketLoginSuccess;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.Session;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(NetHandlerLoginClient.class)
public abstract class LoginSessionMixin {
    @Unique private boolean aether$encrypted;

    @Inject(method = "handleEncryptionRequest", at = @At("HEAD"))
    private void aether$logEncryption(S01PacketEncryptionRequest packet, CallbackInfo ci) {
        aether$encrypted = true;
        if (!NetworkDiagnostics.isEnabled()) return;
        Minecraft mc = Minecraft.getMinecraft();
        Session session = mc.getSession();
        boolean microsoft = session != null && !"0".equals(session.getToken()) && !session.getToken().isEmpty();
        boolean expired = AetherAccounts.isExpired(mc);
        NetworkDiagnostics.logEncryptionRequested();
        NetworkDiagnostics.logAuthSession(microsoft ? "Microsoft" : "Offline", session != null, expired);
    }

    @Inject(method = "handleLoginSuccess", at = @At("RETURN"))
    private void aether$logLoginSuccess(S02PacketLoginSuccess packet, CallbackInfo ci) {
        SharedCapes.onLogin(!aether$encrypted);
        NetworkDiagnostics.logAuthCompleted();
        NetworkDiagnostics.logLoginSuccess();
    }

    @ModifyArg(method = "handleEncryptionRequest", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/network/NetworkManager;closeChannel(Lnet/minecraft/util/IChatComponent;)V"), index = 0)
    private IChatComponent aether$explainOfflineLogin(IChatComponent reason) {
        Session session = Minecraft.getMinecraft().getSession();
        if (NetworkDiagnostics.isEnabled() && reason != null) {
            NetworkDiagnostics.logFailure("Authentication failed", reason.getUnformattedText(), null);
        }
        if (!"0".equals(session.getToken()) || !(reason instanceof ChatComponentTranslation)) return reason;
        for (Object detail : ((ChatComponentTranslation) reason).getFormatArgs()) {
            if (detail instanceof ChatComponentTranslation && "disconnect.loginFailedInfo.invalidSession".equals(
                    ((ChatComponentTranslation) detail).getKey())) {
                System.out.println("[Aether] Server requested session authentication for an offline profile.");
                return new ChatComponentText("The server requested Minecraft authentication for " + session.getUsername()
                    + ".\nYou are using an offline profile. Sign in with the Microsoft account that owns this name"
                    + " or check the server's offline login policy.");
            }
        }
        return reason;
    }
}
