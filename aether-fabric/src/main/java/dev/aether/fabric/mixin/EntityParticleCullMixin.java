package dev.aether.fabric.mixin;

import dev.aether.fabric.performance.ParticleCull;
import net.minecraft.entity.Entity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.Collections;
import java.util.List;

/**
 * Particle Cull: in {@code Entity.moveEntity}, a far particle gets an empty collision list from
 * {@code World.getCollidingBoundingBoxes}. All other moves call the world as vanilla does.
 */
@Mixin(Entity.class)
public abstract class EntityParticleCullMixin {

    @Redirect(
        method = "moveEntity(DDD)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/world/World;getCollidingBoundingBoxes(Lnet/minecraft/entity/Entity;Lnet/minecraft/util/AxisAlignedBB;)Ljava/util/List;"
        ),
        require = 1
    )
    private List<AxisAlignedBB> aether$skipParticleCollision(World world, Entity entity, AxisAlignedBB box) {
        if (ParticleCull.shouldSkip(world, entity)) {
            return Collections.emptyList();
        }
        return world.getCollidingBoundingBoxes(entity, box);
    }
}
