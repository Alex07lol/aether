package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.TimeChangerState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.World;
import net.minecraft.world.storage.WorldInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Time Changer: shifts only the world time value read by World.getCelestialAngle. The client
 * WorldInfo's real worldTime, moon phase, F3 day and server time updates stay untouched.
 */
@Mixin(World.class)
public abstract class WorldTimeChangerMixin {

    @Redirect(
        method = "getCelestialAngle(F)F",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/world/storage/WorldInfo;getWorldTime()J"),
        require = 1
    )
    private long aether$visualWorldTime(WorldInfo info) {
        long real = info.getWorldTime();
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.theWorld.getWorldInfo() != info) {
            return real;
        }
        return TimeChangerState.visualTime(real);
    }
}
