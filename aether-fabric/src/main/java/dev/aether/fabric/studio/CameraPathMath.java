package dev.aether.fabric.studio;

import java.util.List;

/**
 * Pure Java 8 cinematic camera keyframe interpolation with shortest-path angle wrapping.
 */
public final class CameraPathMath {

    public enum Curve { LINEAR, SMOOTHSTEP, EASE_IN_OUT }

    public static final class Keyframe {
        public final long timeMs;
        public final double x, y, z;
        public final float yaw, pitch, roll, fov;

        public Keyframe(long timeMs, double x, double y, double z,
                        float yaw, float pitch, float roll, float fov) {
            this.timeMs = timeMs;
            this.x = x;
            this.y = y;
            this.z = z;
            this.yaw = yaw;
            this.pitch = pitch;
            this.roll = roll;
            this.fov = fov;
        }
    }

    private CameraPathMath() {}

    public static Keyframe sample(List<Keyframe> keys, long timeMs, Curve curve) {
        if (keys == null || keys.isEmpty()) return null;
        if (keys.size() == 1 || timeMs <= keys.get(0).timeMs) return keys.get(0);
        Keyframe last = keys.get(keys.size() - 1);
        if (timeMs >= last.timeMs) return last;

        for (int i = 0; i < keys.size() - 1; i++) {
            Keyframe a = keys.get(i);
            Keyframe b = keys.get(i + 1);
            if (timeMs >= a.timeMs && timeMs <= b.timeMs) {
                double span = Math.max(1.0D, b.timeMs - a.timeMs);
                double rawT = (timeMs - a.timeMs) / span;
                double t = applyCurve(rawT, curve);
                return new Keyframe(
                    timeMs,
                    lerp(a.x, b.x, t),
                    lerp(a.y, b.y, t),
                    lerp(a.z, b.z, t),
                    lerpAngle(a.yaw, b.yaw, (float) t),
                    (float) lerp(a.pitch, b.pitch, t),
                    lerpAngle(a.roll, b.roll, (float) t),
                    (float) lerp(a.fov, b.fov, t));
            }
        }
        return last;
    }

    public static double applyCurve(double t, Curve curve) {
        double c = Math.max(0.0D, Math.min(1.0D, t));
        if (curve == Curve.SMOOTHSTEP) {
            return c * c * (3.0D - 2.0D * c);
        }
        if (curve == Curve.EASE_IN_OUT) {
            return c < 0.5D ? 2.0D * c * c : 1.0D - Math.pow(-2.0D * c + 2.0D, 2.0D) / 2.0D;
        }
        return c;
    }

    public static float wrapDegrees(float deg) {
        float v = deg % 360.0F;
        if (v >= 180.0F) v -= 360.0F;
        if (v < -180.0F) v += 360.0F;
        return v;
    }

    public static float lerpAngle(float a, float b, float t) {
        float delta = wrapDegrees(b - a);
        return wrapDegrees(a + delta * t);
    }

    private static double lerp(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
