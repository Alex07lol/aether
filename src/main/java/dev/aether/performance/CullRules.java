package dev.aether.performance;

/**
 * The culling rules, without Minecraft.
 * <p>
 * The render hook decides whether to draw an entity, and it must be able to say why: too far away,
 * or hidden behind a solid block. Both answers are pure functions here so the rule is unit tested
 * instead of being implied by a mixin nobody can run headlessly.
 * <p>
 * The occlusion probe is deliberately bounded. A ray per entity per frame is affordable only for
 * nearby entities, so beyond {@link #PROBE_LIMIT} blocks the distance test is the only test - which
 * is also where occlusion stops mattering, because a far entity costs little to draw.
 */
public final class CullRules {

    /** Beyond this distance the occlusion probe is skipped, however large the cull distance is. */
    public static final double PROBE_LIMIT = 48.0D;

    private CullRules() {
    }

    public static double distanceSq(double dx, double dy, double dz) {
        return dx * dx + dy * dy + dz * dz;
    }

    /** @return true when the offset is outside the cull distance, i.e. the entity is too far. */
    public static boolean beyond(double maxDistance, double dx, double dy, double dz) {
        if (maxDistance <= 0.0D) {
            return false;
        }
        return distanceSq(dx, dy, dz) > maxDistance * maxDistance;
    }

    /**
     * @param skipHidden whether the occlusion probe is allowed to cull at all
     * @param occluded the probe's answer for this entity this frame
     * @return true when the entity should not be drawn
     */
    public static boolean cull(double maxDistance, double dx, double dy, double dz,
                               boolean skipHidden, boolean occluded) {
        return beyond(maxDistance, dx, dy, dz) || (skipHidden && occluded);
    }

    /** @return the distance the occlusion probe may look, so its per-frame cost stays bounded. */
    public static double probeDistance(double maxDistance) {
        if (maxDistance <= 0.0D) {
            return 0.0D;
        }
        return Math.min(maxDistance, PROBE_LIMIT);
    }

    /** @return true when an entity at this offset is close enough for the probe to be worth running. */
    public static boolean withinProbe(double maxDistance, double dx, double dy, double dz) {
        double probe = probeDistance(maxDistance);
        return probe > 0.0D && distanceSq(dx, dy, dz) <= probe * probe;
    }
}
