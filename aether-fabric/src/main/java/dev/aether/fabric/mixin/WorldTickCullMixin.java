package dev.aether.fabric.mixin;

import dev.aether.fabric.debug.UiProbe;
import dev.aether.fabric.performance.EntityTickCull;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Entity Tick Cull: replaces {@code entity.onUpdate()} inside
 * {@code World.updateEntityWithOptionalForce} with the cheap tick for far mobs.
 */
@Mixin(World.class)
public abstract class WorldTickCullMixin {

    @Redirect(
        method = "updateEntityWithOptionalForce",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/entity/Entity;onUpdate()V"),
        require = 1
    )
    private void aether$tickCull(Entity entity) {
        if (EntityTickCull.shouldSkip((World) (Object) this, entity)) {
            if (UiProbe.HOOKS) UiProbe.hit("distant tick skipped");
            EntityTickCull.cheapTick(entity);
            return;
        }
        entity.onUpdate();
    }
}
