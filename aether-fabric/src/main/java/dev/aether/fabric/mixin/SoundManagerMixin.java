package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.SoundTweaks;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundManager;
import java.util.Map;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Coerce;
import paulscode.sound.SoundSystem;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Sound Tweaks: replaces the {@code ISound.getVolume()} read in
 * {@code SoundManager.getNormalizedVolume} with the module-adjusted volume. The vanilla category
 * volume and master volume are applied after this read, as usual.
 */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {
    @Shadow private int playTime;
    @Shadow @Final private Map<String, Integer> playingSoundsStopTime;

    // Vanilla cannot remove a sound before its stop-check tick, regardless of playing().
    // Test that deadline first so starting a new sound doesn't immediately wait on its decoder.
    // Only the cleanup loop is redirected. Explicit playback queries still reach the device.
    @Redirect(method = "updateAllSounds", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/audio/SoundManager$SoundSystemStarterThread;playing(Ljava/lang/String;)Z"),
        require = 1)
    private boolean aether$deferStopCheck(@Coerce SoundSystem system, String channel) {
        Integer deadline = playingSoundsStopTime.get(channel);
        return (deadline != null && deadline > playTime) || system.playing(channel);
    }


    @Redirect(
        method = "getNormalizedVolume",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/audio/ISound;getVolume()F"),
        require = 1
    )
    private float aether$tweakVolume(ISound sound) {
        return SoundTweaks.adjust(sound.getVolume(), sound);
    }
}
