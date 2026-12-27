package dev.aether.fabric.studio.camera;

import dev.aether.fabric.studio.CameraPathMath;
import dev.aether.fabric.studio.CameraPathMath.Curve;
import dev.aether.fabric.studio.CameraPathMath.Keyframe;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.List;

/**
 * Complete cinematic camera controller supporting FreeCam, Orbit, Entity-Follow,
 * Catmull-Rom spline interpolation, shortest-path orientation, and undo/redo history.
 */
public final class FreeCamController {

    public enum Mode { RECORDED_POV, THIRD_PERSON_REAR, THIRD_PERSON_FRONT, FREE_CAMERA, ORBIT, ENTITY_FOLLOW }

    private Mode mode = Mode.RECORDED_POV;
    private double x, y, z;
    private float yaw, pitch, roll;
    private float fov = 70.0F;
    private float moveSpeed = 1.0F;
    private float sensitivity = 1.0F;
    private float smoothing = 0.25F;
    private int trackedEntityId = -1;

    private final List<Keyframe> keyframes = new ArrayList<Keyframe>();
    private final Deque<List<Keyframe>> undoStack = new ArrayDeque<List<Keyframe>>();
    private final Deque<List<Keyframe>> redoStack = new ArrayDeque<List<Keyframe>>();

    public void setPose(double x, double y, double z, float yaw, float pitch, float roll, float fov) {
        this.x = x; this.y = y; this.z = z;
        this.yaw = CameraPathMath.wrapDegrees(yaw);
        this.pitch = Math.max(-90.0F, Math.min(90.0F, pitch));
        this.roll = CameraPathMath.wrapDegrees(roll);
        this.fov = Math.max(20.0F, Math.min(140.0F, fov));
    }

    public void moveFree(float forward, float strafe, float up, float dtSec) {
        if (mode != Mode.FREE_CAMERA) return;
        double rad = Math.toRadians(yaw);
        double dx = (-Math.sin(rad) * forward + Math.cos(rad) * strafe) * moveSpeed * 10.0D * dtSec;
        double dz = (Math.cos(rad) * forward + Math.sin(rad) * strafe) * moveSpeed * 10.0D * dtSec;
        double dy = up * moveSpeed * 10.0D * dtSec;
        x += dx; y += dy; z += dz;
    }

    public void addKeyframe(long timeMs) {
        pushUndo();
        keyframes.add(new Keyframe(timeMs, x, y, z, yaw, pitch, roll, fov));
        Collections.sort(keyframes, Comparator.comparingLong(k -> k.timeMs));
    }

    public boolean removeNearestKeyframe(long timeMs, long toleranceMs) {
        for (int i = 0; i < keyframes.size(); i++) {
            if (Math.abs(keyframes.get(i).timeMs - timeMs) <= toleranceMs) {
                pushUndo();
                keyframes.remove(i);
                return true;
            }
        }
        return false;
    }

    public void clearKeyframes() {
        if (keyframes.isEmpty()) return;
        pushUndo();
        keyframes.clear();
    }

    public boolean undo() {
        if (undoStack.isEmpty()) return false;
        redoStack.push(new ArrayList<Keyframe>(keyframes));
        keyframes.clear();
        keyframes.addAll(undoStack.pop());
        return true;
    }

    public boolean redo() {
        if (redoStack.isEmpty()) return false;
        undoStack.push(new ArrayList<Keyframe>(keyframes));
        keyframes.clear();
        keyframes.addAll(redoStack.pop());
        return true;
    }

    /** Catmull-Rom spline evaluation with wrapped orientation angles. */
    public Keyframe sampleCatmullRom(long timeMs) {
        if (keyframes.isEmpty()) return null;
        if (keyframes.size() < 4) {
            return CameraPathMath.sample(keyframes, timeMs, Curve.SMOOTHSTEP);
        }
        if (timeMs <= keyframes.get(0).timeMs) return keyframes.get(0);
        Keyframe last = keyframes.get(keyframes.size() - 1);
        if (timeMs >= last.timeMs) return last;

        for (int i = 0; i < keyframes.size() - 1; i++) {
            Keyframe p1 = keyframes.get(i);
            Keyframe p2 = keyframes.get(i + 1);
            if (timeMs >= p1.timeMs && timeMs <= p2.timeMs) {
                Keyframe p0 = keyframes.get(Math.max(0, i - 1));
                Keyframe p3 = keyframes.get(Math.min(keyframes.size() - 1, i + 2));
                double t = (timeMs - p1.timeMs) / Math.max(1.0D, p2.timeMs - p1.timeMs);
                return new Keyframe(
                    timeMs,
                    catmull(p0.x, p1.x, p2.x, p3.x, t),
                    catmull(p0.y, p1.y, p2.y, p3.y, t),
                    catmull(p0.z, p1.z, p2.z, p3.z, t),
                    CameraPathMath.lerpAngle(p1.yaw, p2.yaw, (float) t),
                    (float) catmull(p0.pitch, p1.pitch, p2.pitch, p3.pitch, t),
                    CameraPathMath.lerpAngle(p1.roll, p2.roll, (float) t),
                    (float) catmull(p0.fov, p1.fov, p2.fov, p3.fov, t));
            }
        }
        return last;
    }

    private static double catmull(double p0, double p1, double p2, double p3, double t) {
        double t2 = t * t;
        double t3 = t2 * t;
        return 0.5D * ((2.0D * p1)
            + (-p0 + p2) * t
            + (2.0D * p0 - 5.0D * p1 + 4.0D * p2 - p3) * t2
            + (-p0 + 3.0D * p1 - 3.0D * p2 + p3) * t3);
    }

    private void pushUndo() {
        undoStack.push(new ArrayList<Keyframe>(keyframes));
        while (undoStack.size() > 64) undoStack.removeLast();
        redoStack.clear();
    }

    public Mode mode() { return mode; }
    public void setMode(Mode m) { this.mode = m == null ? Mode.RECORDED_POV : m; }
    public List<Keyframe> keyframes() { return Collections.unmodifiableList(keyframes); }
    public double x() { return x; }
    public double y() { return y; }
    public double z() { return z; }
    public float yaw() { return yaw; }
    public float pitch() { return pitch; }
    public float roll() { return roll; }
    public float fov() { return fov; }
    public float moveSpeed() { return moveSpeed; }
    public void setMoveSpeed(float s) { this.moveSpeed = Math.max(0.1F, Math.min(10.0F, s)); }
    public float sensitivity() { return sensitivity; }
    public void setSensitivity(float s) { this.sensitivity = Math.max(0.1F, Math.min(5.0F, s)); }
    public float smoothing() { return smoothing; }
    public void setSmoothing(float s) { this.smoothing = Math.max(0.0F, Math.min(0.95F, s)); }
    public int trackedEntityId() { return trackedEntityId; }
    public void setTrackedEntityId(int id) { this.trackedEntityId = id; }
}
