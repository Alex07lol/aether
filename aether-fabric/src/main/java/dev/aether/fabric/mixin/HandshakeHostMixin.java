package dev.aether.fabric.mixin;

import dev.aether.fabric.RecentServerTargets;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.EnumConnectionState;
import net.minecraft.network.handshake.client.C00Handshake;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keep the original virtual host on the wire while connecting to the SRV endpoint. */
@Mixin(C00Handshake.class)
public abstract class HandshakeHostMixin {
    @Shadow private String ip;

    @Inject(method="<init>(ILjava/lang/String;ILnet/minecraft/network/EnumConnectionState;)V", at=@At("RETURN"))
    private void aether$loginHost(int protocol, String host, int port, EnumConnectionState state, CallbackInfo ci) {
        if (state != EnumConnectionState.LOGIN) return;
        ServerData server = Minecraft.getMinecraft().getCurrentServerData();
        if (server != null) {
            ip = RecentServerTargets.virtualHost(server.serverIP, host);
        } else {
            String direct = RecentServerTargets.directHost();
            if (direct != null) ip = RecentServerTargets.virtualHost(direct, host);
        }
    }
}
