package dev.aether.fabric.mixin;

import dev.aether.fabric.effect.NameTagRenderer;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NameTagModule;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Controls vanilla overhead labels. While Show Name Tags is off, all labels are hidden. While
 * it is on, a vanilla label is cancelled only for an entity that NameTagRenderer is replacing in
 * this render pass; every other vanilla label stays untouched.
 */
@Mixin(Render.class)
public abstract class RenderNameMixin {
    @Inject(method = "renderLivingLabel", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideName(Entity entity, String name, double x, double y, double z,
                                 int maxDistance, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(NameTagModule.ID);
        if (module == null || !module.isEnabled()) {
            return;
        }
        if (!module.boolValue("show", true) || NameTagRenderer.shouldReplace(entity)) {
            ci.cancel();
        }
    }
}
