package dev.aether.fabric.mixin;

import dev.aether.fabric.RecentServerTargets;
import net.minecraft.client.multiplayer.ServerAddress;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.OldServerPinger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(OldServerPinger.class)
public abstract class ServerPingMixin {
    @Redirect(method="ping", at=@At(value="INVOKE", target="Lnet/minecraft/client/multiplayer/ServerAddress;getIP()Ljava/lang/String;",ordinal=1))
    private String aether$statusHost(ServerAddress endpoint, ServerData server) {
        return RecentServerTargets.virtualHost(server.serverIP, endpoint.getIP());
    }
}
