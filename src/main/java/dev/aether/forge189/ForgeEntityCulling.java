package dev.aether.forge189;

import dev.aether.performance.CullRules;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;

/**
 * Answers the one question {@code performance.entity_culling} asks: should this entity be drawn?
 * <p>
 * The decision itself is {@link CullRules}; this class supplies the two facts it needs - the offset
 * from the camera, and whether a solid block is in the way. The occlusion probe is a vanilla block
 * ray from the camera's eye to the entity's centre, and only an <em>opaque</em> block counts: a ray
 * that stops at glass or a fence would otherwise hide everything seen through a window.
 * <p>
 * The probe is skipped beyond {@link CullRules#PROBE_LIMIT} blocks, where a ray per entity would cost
 * more than drawing the entity it hides.
 */
final class ForgeEntityCulling {

    private ForgeEntityCulling() {
    }

    /**
     * @return true when the entity should be skipped this frame
     */
    static boolean shouldCull(Entity entity, double maxDistance, boolean skipHidden) {
        Minecraft minecraft = Minecraft.getMinecraft();
        if (entity == null || minecraft == null || minecraft.theWorld == null) {
            return false;
        }
        Entity view = minecraft.getRenderViewEntity();
        if (view == null || entity == view || entity == minecraft.thePlayer) {
            return false;
        }

        // Raw tick positions on both sides, so the offset compared here is the same position the
        // distance test sees; the millimetre of interpolation does not change a 16-block decision.
        Vec3 eye = view.getPositionEyes(1.0F);
        double dx = entity.posX - eye.xCoord;
        double dy = entity.posY + entity.height * 0.5D - eye.yCoord;
        double dz = entity.posZ - eye.zCoord;

        if (CullRules.beyond(maxDistance, dx, dy, dz)) {
            return true;
        }
        if (!skipHidden || !CullRules.withinProbe(maxDistance, dx, dy, dz)) {
            return false;
        }
        return occluded(minecraft.theWorld, eye, entity);
    }

    private static boolean occluded(World world, Vec3 eye, Entity entity) {
        Vec3 target = new Vec3(entity.posX, entity.posY + entity.height * 0.5D, entity.posZ);
        MovingObjectPosition hit = world.rayTraceBlocks(eye, target);
        if (hit == null || hit.getBlockPos() == null) {
            return false;
        }
        BlockPos pos = hit.getBlockPos();
        Block block = world.getBlockState(pos).getBlock();
        return block != null && block.isOpaqueCube();
    }
}
