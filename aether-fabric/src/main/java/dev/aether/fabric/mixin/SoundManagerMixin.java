package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.SoundTweaks;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Sound Tweaks: replaces the {@code ISound.getVolume()} read in
 * {@code SoundManager.getNormalizedVolume} with the module-adjusted volume. The vanilla category
 * volume and master volume are applied after this read, as usual.
 */
@Mixin(SoundManager.class)
public abstract class SoundManagerMixin {

    @Redirect(
        method = "getNormalizedVolume",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/audio/ISound;getVolume()F"),
        require = 1
    )
    private float aether$tweakVolume(ISound sound) {
        return SoundTweaks.adjust(sound.getVolume(), sound);
    }
}
