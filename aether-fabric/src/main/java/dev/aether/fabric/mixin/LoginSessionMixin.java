package dev.aether.fabric.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerLoginClient;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.Session;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(NetHandlerLoginClient.class)
public abstract class LoginSessionMixin {
    @ModifyArg(method="handleEncryptionRequest", at=@At(value="INVOKE",
        target="Lnet/minecraft/network/NetworkManager;closeChannel(Lnet/minecraft/util/IChatComponent;)V"), index=0)
    private IChatComponent aether$explainOfflineLogin(IChatComponent reason) {
        Session session = Minecraft.getMinecraft().getSession();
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
