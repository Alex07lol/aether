package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.graphics.AtlasAnisotropy;
import dev.aether.fabric.performance.PerfDiagnostics;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.TextureAnimationsModule;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.IResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Skips atlas frame uploads for paused or rate-throttled vanilla block animations
 * while keeping clock and compass sprites responsive at 20Hz.
 * <p>
 * Note: {@code tickInterval} only reduces update cadence (e.g. 10Hz or 5Hz) and never
 * expires stationary visible chunks, so static water/lava/fire/portals continue animating.
 */
@Mixin(TextureMap.class)
public abstract class TextureMapMixin {
    @Unique private boolean aether$animationsOn;
    @Unique private boolean aether$water = true;
    @Unique private boolean aether$lava = true;
    @Unique private boolean aether$fire = true;
    @Unique private boolean aether$portal = true;
    @Unique private boolean aether$other = true;
    @Unique private boolean aether$throttleSkipTick;
    @Unique private boolean aether$smartAnimations;
    @Unique private int aether$animTick;

    @Inject(method = "loadTextureAtlas(Lnet/minecraft/client/resources/IResourceManager;)V",
        at = @At("HEAD"), require = 1)
    private void aether$registerCtm(IResourceManager resources, CallbackInfo ci) {
        dev.aether.fabric.graphics.PackCtm.register((TextureMap)(Object)this, resources);
    }

    @Inject(method = "loadTextureAtlas(Lnet/minecraft/client/resources/IResourceManager;)V",
        at = @At("TAIL"), require = 1)
    private void aether$filterAtlas(IResourceManager resources, CallbackInfo ci) {
        dev.aether.fabric.graphics.PackCtm.publish((TextureMap)(Object)this);
        AtlasAnisotropy.apply((TextureMap) (Object) this);
    }

    @Inject(method = "updateAnimations", at = @At("HEAD"), require = 1)
    private void aether$refreshAnimationFlags(CallbackInfo ci) {
        aether$animTick++;
        AbstractModule module = AbstractModule.getModule(TextureAnimationsModule.ID);
        AbstractModule smart = AbstractModule.getModule(dev.aether.module.impl.performance.SmartAnimationsModule.ID);
        aether$smartAnimations = smart != null && smart.isEnabled();
        int adaptive = dev.aether.module.impl.performance.AdaptiveModule.animationInterval();
        if (module == null || !module.isEnabled()) {
            aether$animationsOn = adaptive > 1 || aether$smartAnimations;
            aether$water = aether$lava = aether$fire = aether$portal = aether$other = true;
            aether$throttleSkipTick = adaptive > 1 && aether$animTick % adaptive != 0;
            return;
        }
        aether$animationsOn = true;
        aether$water = module.boolValue("water", true);
        aether$lava = module.boolValue("lava", true);
        aether$fire = module.boolValue("fire", true);
        aether$portal = module.boolValue("portal", true);
        aether$other = module.boolValue("other", true);
        int interval = Math.max(Math.max(1, adaptive), module.intValue("tickInterval", 1));
        aether$throttleSkipTick = interval > 1 && (aether$animTick % interval) != 0;
    }

    @Redirect(method = "updateAnimations()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;updateAnimation()V"), require = 1)
    private void aether$updateSelectedAnimation(TextureAtlasSprite sprite) {
        if (!aether$animationsOn) {
            sprite.updateAnimation();
            PerfDiagnostics.recordSpriteUpload(false);
            return;
        }
        if (UiProbe.HOOKS) UiProbe.hit("animation filter");
        String name = sprite.getIconName();
        boolean isClockOrCompass = name.endsWith("/clock") || name.endsWith("/compass");
        if (isClockOrCompass) {
            sprite.updateAnimation();
            PerfDiagnostics.recordSpriteUpload(false);
            return;
        }
        if (aether$throttleSkipTick) {
            PerfDiagnostics.recordSpriteUpload(true);
            return;
        }
        if (aether$smartAnimations) {
            boolean isOther = !(name.endsWith("/water_still") || name.endsWith("/water_flow")
                || name.endsWith("/lava_still") || name.endsWith("/lava_flow")
                || name.endsWith("/fire_layer_0") || name.endsWith("/fire_layer_1")
                || name.endsWith("/portal"));
            int step = isOther ? 4 : 2;
            if ((aether$animTick % step) != 0) {
                PerfDiagnostics.recordSpriteUpload(true);
                return;
            }
        }
        boolean allowed;
        if (name.endsWith("/water_still") || name.endsWith("/water_flow")) {
            allowed = aether$water;
        } else if (name.endsWith("/lava_still") || name.endsWith("/lava_flow")) {
            allowed = aether$lava;
        } else if (name.endsWith("/fire_layer_0") || name.endsWith("/fire_layer_1")) {
            allowed = aether$fire;
        } else if (name.endsWith("/portal")) {
            allowed = aether$portal;
        } else {
            allowed = aether$other;
        }
        if (allowed) {
            sprite.updateAnimation();
            PerfDiagnostics.recordSpriteUpload(false);
        } else {
            PerfDiagnostics.recordSpriteUpload(true);
        }
    }
}
