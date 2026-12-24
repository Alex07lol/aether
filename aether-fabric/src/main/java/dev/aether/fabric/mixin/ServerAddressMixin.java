package dev.aether.fabric.mixin;

import dev.aether.fabric.RecentServerTargets;
import net.minecraft.client.multiplayer.ServerAddress;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keep a recent SRV target if the second lookup during Join falls back to the web host. */
@Mixin(ServerAddress.class)
public abstract class ServerAddressMixin {
    @Unique private static final RecentServerTargets aether$recent = new RecentServerTargets();

    @Inject(method = "getServerAddress", at = @At("HEAD"), cancellable = true)
    private static void aether$reuseTarget(String host, CallbackInfoReturnable<String[]> result) {
        String[] target = aether$recent.cached(host, System.nanoTime());
        if (target != null) result.setReturnValue(target);
    }

    @org.spongepowered.asm.mixin.injection.Redirect(method = "getServerAddress",
        at = @At(value = "INVOKE", target = "Ljavax/naming/directory/DirContext;getAttributes(Ljava/lang/String;[Ljava/lang/String;)Ljavax/naming/directory/Attributes;", remap = false), require = 1)
    private static javax.naming.directory.Attributes aether$query(javax.naming.directory.DirContext context,
            String name, String[] types) throws javax.naming.NamingException {
        try {
            context.addToEnvironment("com.sun.jndi.dns.timeout.initial", "700");
            context.addToEnvironment("com.sun.jndi.dns.timeout.retries", "2");
            return context.getAttributes(name, types);
        } finally {
            context.close();
        }
    }

    @Inject(method = "getServerAddress", at = @At("RETURN"), cancellable = true)
    private static void aether$rememberTarget(String host, CallbackInfoReturnable<String[]> result) {
        String[] address = result.getReturnValue();
        if (address[0].length() > 1 && address[0].endsWith(".")) {
            address[0] = address[0].substring(0, address[0].length() - 1);
        }
        String[] target = aether$recent.resolve(host, address, System.nanoTime());
        if (target != address) result.setReturnValue(target);
    }
}
