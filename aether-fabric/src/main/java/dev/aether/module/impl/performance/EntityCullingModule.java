package dev.aether.module.impl.performance;

import dev.aether.fabric.effect.FreelookState;
import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.item.EntityArmorStand;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import net.minecraft.entity.player.EntityPlayer;

/**
 * Entity culling for the render path.
 *
 * <p>{@code RenderManagerMixin} calls {@link #shouldCull} before every entity render; the answer is
 * driven by this module's state and its settings. Players are never culled, so PvP opponents
 * cannot become invisible.</p>
 */
public class EntityCullingModule extends AbstractModule {

    public static final String ID = "entity_culling";

    /** Default distance cap when only the FPS Optimizer switch is on. */
    public static final double DEFAULT_DISTANCE = 128.0;
    /** Half-angle of the cone kept visible, in degrees: wide enough for the largest FOV. */
    public static final double VIEW_HALF_ANGLE = 100.0;
    private static final double VIEW_COSINE_SQUARED = Math.cos(Math.toRadians(180.0 - VIEW_HALF_ANGLE))
        * Math.cos(Math.toRadians(180.0 - VIEW_HALF_ANGLE));
    private static Entity cachedViewer;
    private static float cachedYaw = Float.NaN;
    private static float cachedPitch = Float.NaN;
    private static double cachedForwardX;
    private static double cachedForwardY;
    private static double cachedForwardZ;

    public EntityCullingModule() {
        super(ModuleMetadata.builder(ID, "Entity Culling")
            .category(ModuleCategory.PERFORMANCE)
            .description("Skips drawing entities outside the camera view and beyond chosen limits")
            .build());

        addBool("gpuItems", "GPU Occlusion (OpenGL)", false)
            .description("Experimental visibility tests for distant dropped items and XP. May cost more than drawing them.");
        addBool("frustumCulling", "View Cone Culling", true)
            .description("Skip entities behind the camera; players are never culled");
        addNumber("distance", "Cull Distance", 128, 32, 256, 8)
            .description("Skip every non-player entity farther than this many blocks");
        addBool("verticalCulling", "Vertical View Culling", true)
            .description("Use the full 3D look direction, not only the horizontal yaw");
        addBool("cullItems", "Cull Dropped Items", false)
            .description("Skip dropped items beyond the item distance");
        addNumber("itemDistance", "Item Cull Distance", 64, 16, 128, 8)
            .description("Distance limit for dropped items");
        addBool("cullXp", "Cull XP Orbs", false)
            .description("Skip experience orbs beyond the XP distance");
        addNumber("xpDistance", "XP Cull Distance", 32, 8, 128, 8)
            .description("Distance limit for experience orbs");
        addBool("cullMobs", "Cull Mobs", false)
            .description("Skip living mobs beyond the mob distance");
        addNumber("mobDistance", "Mob Cull Distance", 96, 32, 192, 8)
            .description("Distance limit for living mobs");
        addBool("cullOther", "Cull Other Entities", false)
            .description("Skip projectiles, armor stands, boats, minecarts and other entities beyond the distance");
        addNumber("otherDistance", "Other Cull Distance", 64, 16, 128, 8)
            .description("Distance limit for other entities");
    }

    /**
     * Decides whether {@code entity} may be skipped for the camera at {@code viewer}.
     *
     * @return true when the module or FPS Optimizer culling is on and the entity is outside the
     *     view cone or beyond its category limit
     */
    private static AbstractModule cachedSelf;

    public static boolean gpuEnabled() {
        if (cachedSelf == null) cachedSelf = AbstractModule.getModule(ID);
        return cachedSelf != null && cachedSelf.isEnabled() && cachedSelf.boolValue("gpuItems", false);
    }
    private static AbstractModule cachedOptimizer;

    public static boolean shouldCull(Entity entity, Entity viewer) {
        AbstractModule module = cachedSelf;
        if (module == null) module = cachedSelf = AbstractModule.getModule(ID);
        AbstractModule optimizer = cachedOptimizer;
        if (optimizer == null) optimizer = cachedOptimizer = AbstractModule.getModule(FpsOptimizerModule.ID);
        boolean direct = module != null && module.isEnabled();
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
        double maxDistance = direct ? (double)module.intValue("distance", 128) : DEFAULT_DISTANCE;
        if (distanceSquared > maxDistance * maxDistance) {
            return true;
        }
        if (direct && shouldCullCategory(module, entity, distanceSquared)) {
            return true;
        }
        boolean cone = !direct || module.boolValue("frustumCulling", true);
        if (!cone) {
            return false;
        }
        if (distanceSquared < 4.0) {
            return false;
        }

        float yaw = FreelookState.isActive() ? FreelookState.renderYaw() : viewer.rotationYaw;
        float pitch = FreelookState.isActive() ? FreelookState.renderPitch() : viewer.rotationPitch;
        if (cachedViewer != viewer || cachedYaw != yaw || cachedPitch != pitch) {
            double yawRadians = Math.toRadians(yaw);
            double pitchRadians = Math.toRadians(pitch);
            double cosPitch = Math.cos(pitchRadians);
            cachedViewer = viewer;
            cachedYaw = yaw;
            cachedPitch = pitch;
            cachedForwardX = -Math.sin(yawRadians) * cosPitch;
            cachedForwardY = -Math.sin(pitchRadians);
            cachedForwardZ = Math.cos(yawRadians) * cosPitch;
        }

        if (direct && module.boolValue("verticalCulling", true)) {
            double dot = dx * cachedForwardX + dy * cachedForwardY + dz * cachedForwardZ;
            if (dot >= 0.0) {
                return false;
            }
            return dot * dot > VIEW_COSINE_SQUARED * distanceSquared;
        }

        double horizontalSquared = dx * dx + dz * dz;
        if (horizontalSquared < 0.0001) {
            return false;
        }
        // The cone's half angle is >90 degrees, so its cosine is negative. Compare against
        // the equivalent forward cone's positive cosine using a squared dot test and avoid a
        // square root for every rendered entity.
        double dot = dx * -Math.sin(Math.toRadians(yaw)) + dz * Math.cos(Math.toRadians(yaw));
        if (dot >= 0.0) {
            return false;
        }
        return dot * dot > VIEW_COSINE_SQUARED * horizontalSquared;
    }

    private static boolean shouldCullCategory(AbstractModule module, Entity entity, double distanceSquared) {
        String toggles;
        String distanceKey;
        int defaultDistance;
        if (entity instanceof EntityItem) {
            toggles = "cullItems";
            distanceKey = "itemDistance";
            defaultDistance = 64;
        } else if (entity instanceof EntityXPOrb) {
            toggles = "cullXp";
            distanceKey = "xpDistance";
            defaultDistance = 32;
        } else if (entity instanceof EntityArmorStand) {
            toggles = "cullOther";
            distanceKey = "otherDistance";
            defaultDistance = 64;
        } else if (entity instanceof EntityLivingBase) {
            toggles = "cullMobs";
            distanceKey = "mobDistance";
            defaultDistance = 96;
        } else {
            toggles = "cullOther";
            distanceKey = "otherDistance";
            defaultDistance = 64;
        }
        if (!module.boolValue(toggles, false)) {
            return false;
        }
        double limit = module.intValue(distanceKey, defaultDistance);
        return distanceSquared > limit * limit;
    }
}
