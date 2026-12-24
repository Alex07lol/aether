package dev.aether.fabric.mixin;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.network.OldServerPinger;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Retry once on the list's existing worker thread. Never retry a login. */
@Mixin(targets = "net.minecraft.client.gui.ServerListEntryNormal$1")
public abstract class ServerListPingRetryMixin {
    @Redirect(method = "run", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/network/OldServerPinger;ping(Lnet/minecraft/client/multiplayer/ServerData;)V"))
    private void aether$ping(OldServerPinger pinger, ServerData server) throws Exception {
        try {
            pinger.ping(server);
        } catch (Exception failure) {
            failure.printStackTrace();
            if (!(failure instanceof java.io.IOException) && !(failure instanceof io.netty.channel.ChannelException))
                throw failure;
            System.out.println("[Aether] Retrying server list ping after " + failure.getClass().getSimpleName());
            try {
                Thread.sleep(250);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw failure;
            }
            pinger.ping(server);
        }
    }
}
