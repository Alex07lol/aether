package dev.aether.fabric.performance;

/** Stale or unconfirmed GPU samples always fail open. */
public final class VisibilitySample {
    private int tick, id;
    private double x, y, z;
    private float pitch, yaw;
    private boolean hidden;

    public void submit(int frame, int entityId, double dx, double dy, double dz, float viewPitch, float viewYaw) {
        id = entityId;
        tick = frame;
        x = dx; y = dy; z = dz;
        pitch = viewPitch; yaw = viewYaw;
        hidden = false;
    }

    public void complete(boolean occluded) { hidden = occluded; }

    public boolean fresh(int frame, int entityId, double dx, double dy, double dz, float viewPitch, float viewYaw) {
        return entityId == id && frame - tick >= 0 && frame - tick <= 4
                && Math.abs(x - dx) < .1 && Math.abs(y - dy) < .1 && Math.abs(z - dz) < .1
                && Math.abs(pitch - viewPitch) < 1 && Math.abs(yaw - viewYaw) < 1;
    }

    public boolean hidden() { return hidden; }
}
