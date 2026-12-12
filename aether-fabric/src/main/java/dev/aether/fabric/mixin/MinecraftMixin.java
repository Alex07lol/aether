package dev.aether.fabric.mixin;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.fabric.Bench;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Publishes the module settings to the renderer once per client tick, so toggling motion blur or
 * moving the strength slider takes effect on the next frame.
 */
@Mixin(Minecraft.class)
public abstract class MinecraftMixin {

    private static boolean tickLogged;

    @Inject(method = "runTick", at = @At("RETURN"), require = 0)
    private void aether$syncSettings(CallbackInfo ci) {
        if (!tickLogged) {
            tickLogged = true;
            System.out.println("[Aether] MinecraftMixin hook fired (runTick RETURN)");
        }
        AetherFabricClient.onClientTick(Minecraft.getMinecraft());
        Bench.tick();
    }
}
