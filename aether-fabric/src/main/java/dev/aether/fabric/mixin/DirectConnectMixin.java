package dev.aether.fabric.mixin;

import dev.aether.fabric.RecentServerTargets;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/** Resolve SRV records for launcher --server joins, which skip ServerAddress.fromString. */
@Mixin(GuiConnecting.class)
public abstract class DirectConnectMixin {
    @ModifyArgs(
        method = "<init>(Lnet/minecraft/client/gui/GuiScreen;Lnet/minecraft/client/Minecraft;Ljava/lang/String;I)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/GuiConnecting;connect(Ljava/lang/String;I)V"),
        require = 1)
    private static void aether$resolveSrv(Args args) {
        String host = args.get(0);
        int port = args.get(1);
        if (host == null || host.isEmpty()) return;
        try {
            ServerAddress address = ServerAddress.fromString(host);
            String resolved = address.getIP();
            int resolvedPort = address.getPort();
            if (resolved == null || resolved.isEmpty()) return;
            if (!resolved.equalsIgnoreCase(host) || resolvedPort != port) {
                RecentServerTargets.setDirectHost(host);
                args.set(0, resolved);
                args.set(1, resolvedPort);
            }
        } catch (Throwable ignored) {
            // Keep the entered host when DNS lookup fails.
        }
    }
}
