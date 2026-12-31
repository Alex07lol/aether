package dev.aether.fabric.mixin;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface WindowResize {
    @Invoker("resize") void aether$resize(int width, int height);
}
