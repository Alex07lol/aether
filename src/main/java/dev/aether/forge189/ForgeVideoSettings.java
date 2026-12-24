package dev.aether.forge189;

import dev.aether.video.VideoOptions;
import dev.aether.video.VideoSettings;

import net.minecraft.client.Minecraft;

/**
 * The live {@link VideoSettings}: the game's own {@code GameSettings} values, read and written
 * through {@link Mc189Compat} so the same code works against obfuscated and deobfuscated names.
 * <p>
 * Values are clamped here as well as in the model, because the game's options screen only offers a
 * range and a slider drag or a stale config could otherwise ask for a value it cannot show.
 */
public final class ForgeVideoSettings implements VideoSettings {

    private static Object gameSettings() {
        return Minecraft.getMinecraft().gameSettings;
    }

    public int renderDistance() {
        return Mc189Compat.renderDistanceChunks(gameSettings());
    }

    public void setRenderDistance(int chunks) {
        Mc189Compat.setRenderDistanceChunks(gameSettings(),
            clamp(chunks, VideoOptions.MIN_RENDER_DISTANCE, VideoOptions.MAX_RENDER_DISTANCE));
    }

    public int maxFramerate() {
        return Mc189Compat.limitFramerate(gameSettings());
    }

    public void setMaxFramerate(int fps) {
        Mc189Compat.setLimitFramerate(gameSettings(),
            clamp(fps, VideoOptions.MIN_FRAMERATE, VideoOptions.MAX_FRAMERATE));
    }

    public int particles() {
        return clamp(Mc189Compat.particleSetting(gameSettings()), 0,
            VideoOptions.PARTICLE_CHOICES.length - 1);
    }

    public void setParticles(int level) {
        Mc189Compat.setParticleSetting(gameSettings(),
            clamp(level, 0, VideoOptions.PARTICLE_CHOICES.length - 1));
    }

    public int clouds() {
        return clamp(Mc189Compat.clouds(gameSettings()), 0, VideoOptions.CLOUD_CHOICES.length - 1);
    }

    public void setClouds(int level) {
        Mc189Compat.setClouds(gameSettings(),
            clamp(level, 0, VideoOptions.CLOUD_CHOICES.length - 1));
    }

    public boolean smoothLighting() {
        return Mc189Compat.ambientOcclusion(gameSettings()) != 0;
    }

    public void setSmoothLighting(boolean enabled) {
        Mc189Compat.setAmbientOcclusion(gameSettings(), enabled ? 1 : 0);
    }

    public boolean entityShadows() {
        return Mc189Compat.entityShadows(gameSettings());
    }

    public void setEntityShadows(boolean enabled) {
        Mc189Compat.setEntityShadows(gameSettings(), enabled);
    }

    public double brightness() {
        return Math.max(0.0D, Math.min(1.0D, Mc189Compat.gammaSetting(gameSettings())));
    }

    public void setBrightness(double value) {
        double clamped = Math.max(0.0D, Math.min(1.0D, value));
        Mc189Compat.setGammaSetting(gameSettings(), (float) clamped);
    }

    public void save() {
        Mc189Compat.saveOptions(gameSettings());
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
