package dev.aether.fabric.mixin;

import dev.aether.fabric.net.NetworkDiagnostics;
import dev.aether.fabric.net.ServerEndpoint;
import net.minecraft.client.multiplayer.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Preserves vanilla 1.8.9 JNDI SRV resolution first, bounds broken local DNS
 * timeouts, and falls back to DNS-over-HTTPS SRV lookup when JNDI returns no SRV.
 */
@Mixin(ServerAddress.class)
public abstract class ServerAddressMixin {

    @Redirect(
        method = "getServerAddress",
        at = @At(value = "INVOKE",
            target = "Ljavax/naming/directory/DirContext;getAttributes(Ljava/lang/String;[Ljava/lang/String;)Ljavax/naming/directory/Attributes;",
            remap = false),
        require = 1)
    private static javax.naming.directory.Attributes aether$boundedJndiQuery(
            javax.naming.directory.DirContext context, String name, String[] types)
            throws javax.naming.NamingException {
        try {
            context.addToEnvironment("com.sun.jndi.dns.timeout.initial", "1000");
            context.addToEnvironment("com.sun.jndi.dns.timeout.retries", "1");
            return context.getAttributes(name, types);
        } finally {
            context.close();
        }
    }

    @Inject(method = "getServerAddress", at = @At("RETURN"), cancellable = true)
    private static void aether$normalizeAndFallbackSrv(String host, CallbackInfoReturnable<String[]> result) {
        String[] address = result.getReturnValue();
        if (address != null && address.length >= 2 && address[0] != null) {
            if (address[0].length() > 1 && address[0].endsWith(".")) {
                address[0] = address[0].substring(0, address[0].length() - 1);
            }
            if (host != null && host.equalsIgnoreCase(address[0]) && "25565".equals(address[1])) {
                String[] doh = ServerEndpoint.resolveSrvFallback(host);
                if (doh != null) {
                    result.setReturnValue(doh);
                    address = doh;
                }
            }
            if (NetworkDiagnostics.isEnabled()) {
                int port = 25565;
                try {
                    port = Integer.parseInt(address[1]);
                } catch (NumberFormatException ignored) {
                }
                NetworkDiagnostics.logSrv(address[0], port);
            }
        }
    }
}
