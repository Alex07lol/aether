package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.TextureAnimationsModule;
import dev.aether.fabric.graphics.AtlasAnisotropy;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.resources.IResourceManager;

/** Skips atlas frame uploads for paused vanilla block animations. */
@Mixin(TextureMap.class)
public abstract class TextureMapMixin {
    @Unique private boolean aether$animationsOn;
    @Unique private boolean aether$water = true;
    @Unique private boolean aether$lava = true;
    @Unique private boolean aether$fire = true;
    @Unique private boolean aether$portal = true;
    @Unique private boolean aether$other = true;

    @Inject(method = "loadTextureAtlas(Lnet/minecraft/client/resources/IResourceManager;)V",
        at = @At("TAIL"), require = 1)
    private void aether$filterAtlas(IResourceManager resources, CallbackInfo ci) {
        AtlasAnisotropy.apply((TextureMap) (Object) this);
    }

    /**
     * Reads the module state once per atlas animation update, not once per sprite. That keeps
     * the per-sprite loop down to one boolean check when the module is off and a few field
     * compares when it is on.
     */
    @Inject(method = "updateAnimations", at = @At("HEAD"), require = 1)
    private void aether$refreshAnimationFlags(CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(TextureAnimationsModule.ID);
        if (module == null || !module.isEnabled()) {
            aether$animationsOn = false;
            return;
        }
        aether$animationsOn = true;
        aether$water = module.boolValue("water", true);
        aether$lava = module.boolValue("lava", true);
        aether$fire = module.boolValue("fire", true);
        aether$portal = module.boolValue("portal", true);
        aether$other = module.boolValue("other", true);
    }

    @Redirect(method = "updateAnimations()V", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;updateAnimation()V"), require = 1)
    private void aether$updateSelectedAnimation(TextureAtlasSprite sprite) {
        if (!aether$animationsOn) {
            sprite.updateAnimation();
            return;
        }
        if (UiProbe.HOOKS) UiProbe.hit("animation filter");
        String name = sprite.getIconName();
        if (name.endsWith("/water_still") || name.endsWith("/water_flow")) {
            if (aether$water) sprite.updateAnimation();
        } else if (name.endsWith("/lava_still") || name.endsWith("/lava_flow")) {
            if (aether$lava) sprite.updateAnimation();
        } else if (name.endsWith("/fire_layer_0") || name.endsWith("/fire_layer_1")) {
            if (aether$fire) sprite.updateAnimation();
        } else if (name.endsWith("/portal")) {
            if (aether$portal) sprite.updateAnimation();
        } else if (!name.endsWith("/clock") && !name.endsWith("/compass")) {
            if (aether$other) sprite.updateAnimation();
        }
    }
}
