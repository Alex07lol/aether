package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;

/**
 * Entity culling for the render path.
 *
 * <p>{@code RenderManagerMixin} calls {@link #shouldCull} before every entity render; the answer is
 * driven by this module's state and its view-cone setting. Players are never culled, so PvP
 * opponents cannot become invisible.</p>
 */
public class EntityCullingModule extends AbstractModule {

    public static final String ID = "entity_culling";

    /** Entities farther than this are culled regardless of the view cone. */
    public static final double MAX_DISTANCE = 128.0;
    private static final double MAX_DISTANCE_SQUARED = MAX_DISTANCE * MAX_DISTANCE;
    /** Half-angle of the cone kept visible, in degrees: wide enough for the largest FOV. */
    public static final double VIEW_HALF_ANGLE = 100.0;
    private static final double VIEW_COSINE_SQUARED = Math.cos(Math.toRadians(180.0 - VIEW_HALF_ANGLE))
        * Math.cos(Math.toRadians(180.0 - VIEW_HALF_ANGLE));
    private static Entity cachedViewer;
    private static float cachedYaw = Float.NaN;
    private static double cachedForwardX;
    private static double cachedForwardZ;

    public EntityCullingModule() {
        super(ModuleMetadata.builder(ID, "Entity Culling")
            .category(ModuleCategory.PERFORMANCE)
            .description("Skips drawing entities outside the camera's view cone")
            .build());

        addBool("frustumCulling", "View Cone Culling", true)
            .description("Skip entities behind the camera; players are never culled");
    }

    /**
     * Decides whether {@code entity} may be skipped for the camera at {@code viewer}.
     *
     * @return true when the module is on, culling is enabled and the entity is outside the cone or
     *     beyond the distance cap
     */
    public static boolean shouldCull(Entity entity, Entity viewer) {
        AbstractModule module = AbstractModule.getModule(ID);
        AbstractModule optimizer = AbstractModule.getModule(FpsOptimizerModule.ID);
        boolean direct = module != null && module.isEnabled()
            && module.boolValue("frustumCulling", true);
        boolean optimized = optimizer != null && optimizer.isEnabled()
            && optimizer.boolValue("entityCulling", true);
        if (!direct && !optimized) {
            return false;
        }
        if (entity == null || viewer == null || entity == viewer) {
            return false;
        }
        // Never hide players: an invisible opponent is worse than a slow frame.
        if (entity instanceof EntityPlayer) {
            return false;
        }
        double dx = entity.posX - viewer.posX;
        double dy = entity.posY - viewer.posY;
        double dz = entity.posZ - viewer.posZ;
        double distanceSquared = dx * dx + dy * dy + dz * dz;
        if (distanceSquared > MAX_DISTANCE_SQUARED) {
            return true;
        }
        double horizontalSquared = dx * dx + dz * dz;
        if (horizontalSquared < 0.0001 || distanceSquared < 4.0) {
            return false;
        }
        float yaw = viewer.rotationYaw;
        if (cachedViewer != viewer || cachedYaw != yaw) {
            double radians = Math.toRadians(yaw);
            cachedViewer = viewer;
            cachedYaw = yaw;
            cachedForwardX = -Math.sin(radians);
            cachedForwardZ = Math.cos(radians);
        }
        // The cone's half angle is >90 degrees, so its cosine is negative. Compare against
        // the equivalent forward cone's positive cosine using a squared dot test and avoid a
        // square root for every rendered entity.
        double dot = (dx * cachedForwardX + dz * cachedForwardZ);
        if (dot >= 0.0) return false;
        return dot * dot > VIEW_COSINE_SQUARED * horizontalSquared;
    }
}
