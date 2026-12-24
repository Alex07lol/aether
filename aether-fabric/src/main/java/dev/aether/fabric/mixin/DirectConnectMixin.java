package dev.aether.fabric.mixin;

import dev.aether.fabric.net.NetworkDiagnostics;
import dev.aether.fabric.net.ServerEndpoint;
import net.minecraft.client.multiplayer.GuiConnecting;
import net.minecraft.client.multiplayer.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

/**
 * Preserves explicit ports and IPv6 addresses on direct/launcher connections,
 * and resolves SRV records only for domain names on the default port (25565).
 */
@Mixin(GuiConnecting.class)
public abstract class DirectConnectMixin {
    @ModifyArgs(
        method = "<init>(Lnet/minecraft/client/gui/GuiScreen;Lnet/minecraft/client/Minecraft;Ljava/lang/String;I)V",
        at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/GuiConnecting;connect(Ljava/lang/String;I)V"),
        require = 1)
    private static void aether$resolveSrv(Args args) {
        String rawHost = args.get(0);
        int rawPort = args.get(1);
        ServerEndpoint.setPendingVirtualHost(null);
        if (rawHost == null || rawHost.isEmpty()) return;

        ServerEndpoint.Parsed parsed = ServerEndpoint.parse(rawHost, rawPort);
        NetworkDiagnostics.startAttempt(parsed.host, parsed.port);

        if (!ServerEndpoint.shouldResolveSrv(parsed.host, parsed.port, parsed.explicitPort)) {
            args.set(0, parsed.host);
            args.set(1, parsed.port);
            NetworkDiagnostics.logEndpoint(parsed.host, parsed.port);
            return;
        }

        try {
            ServerAddress address = ServerAddress.fromString(parsed.host);
            String resolved = address.getIP();
            int resolvedPort = address.getPort();
            if (resolved == null || resolved.isEmpty()) return;
            if (!resolved.equalsIgnoreCase(parsed.host) || resolvedPort != parsed.port) {
                ServerEndpoint.setPendingVirtualHost(parsed.host);
                args.set(0, resolved);
                args.set(1, resolvedPort);
                NetworkDiagnostics.logEndpoint(resolved, resolvedPort);
            } else {
                NetworkDiagnostics.logEndpoint(parsed.host, parsed.port);
            }
        } catch (Throwable error) {
            NetworkDiagnostics.logFailure("DNS/SRV lookup failed", parsed.host, error);
        }
    }

    @Inject(
        method = "<init>(Lnet/minecraft/client/gui/GuiScreen;Lnet/minecraft/client/Minecraft;Ljava/lang/String;I)V",
        at = @At("RETURN"))
    private void aether$clearPendingHost(CallbackInfo ci) {
        ServerEndpoint.setPendingVirtualHost(null);
    }
}
