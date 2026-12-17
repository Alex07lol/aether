package dev.aether.fabric.mixin;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.NameTagModule;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Controls vanilla overhead labels. While the Name Tag module is on, vanilla labels are
 * suppressed because {@code NameTagRenderer} draws them with the module's own scale, colours,
 * background and armour setting.
 */
@Mixin(Render.class)
public abstract class RenderNameMixin {
    @Inject(method = "renderLivingLabel", at = @At("HEAD"), cancellable = true, require = 1)
    private void aether$hideName(Entity entity, String name, double x, double y, double z,
                                 int maxDistance, CallbackInfo ci) {
        AbstractModule module = AbstractModule.getModule(NameTagModule.ID);
        if (module != null && module.isEnabled()) {
            ci.cancel();
        }
    }
}
