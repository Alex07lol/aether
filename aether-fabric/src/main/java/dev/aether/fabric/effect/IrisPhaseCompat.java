package dev.aether.fabric.effect;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * Optional compatibility bridge for Astatine's world rendering phase API. Astatine and Iris are
 * not compile-time dependencies, so every lookup is soft and every failure disables this bridge
 * without affecting the rest of the client.
 */
public final class IrisPhaseCompat {

    private static boolean resolved;
    private static Method phaseMethod;
    private static Method currentPhaseMethod;
    private static Object rainSnow;
    private static Object none;
    private static boolean failed;

    private IrisPhaseCompat() {
    }

    private static synchronized void resolve() {
        if (resolved) {
            return;
        }
        resolved = true;
        try {
            Class<?> shaderpacks = Class.forName("yt.ren.astatine.shaderpack.Shaderpacks");
            Class<?> phaseClass = Class.forName("net.irisshaders.iris.pipeline.WorldRenderingPhase");
            Field rain = phaseClass.getField("RAIN_SNOW");
            Field empty = phaseClass.getField("NONE");
            rainSnow = rain.get(null);
            none = empty.get(null);
            phaseMethod = shaderpacks.getMethod("phase", phaseClass);
            try {
                currentPhaseMethod = shaderpacks.getMethod("currentPhase");
            } catch (NoSuchMethodException ignored) {
                currentPhaseMethod = null;
            }
        } catch (Throwable ignored) {
            phaseMethod = null;
            currentPhaseMethod = null;
            rainSnow = null;
            none = null;
        }
    }

    /** Sets RAIN_SNOW before a replacement weather draw and returns the previous phase. */
    public static Object beginWeather() {
        resolve();
        if (phaseMethod == null || rainSnow == null) {
            return null;
        }
        Object previous = none;
        try {
            if (currentPhaseMethod != null) {
                Object current = currentPhaseMethod.invoke(null);
                // If Astatine's HEAD hook already entered RAIN_SNOW, its own RETURN reset will
                // be skipped by our cancel. Restore to NONE after our draw, not to RAIN_SNOW.
                if (current != null && current != rainSnow) {
                    previous = current;
                }
            }
            phaseMethod.invoke(null, rainSnow);
        } catch (Throwable error) {
            reportOnce(error);
            return null;
        }
        return previous;
    }

    /** Restores the phase saved by beginWeather, or NONE when no previous phase was read. */
    public static void endWeather(Object previous) {
        resolve();
        if (phaseMethod == null) {
            return;
        }
        try {
            Object target = previous != null ? previous : none;
            if (target == null) {
                target = none;
            }
            if (target != null) {
                phaseMethod.invoke(null, target);
            }
        } catch (Throwable error) {
            reportOnce(error);
        }
    }

    /**
     * Called when Aether cancels renderRainSnow without drawing. If Astatine's HEAD hook already
     * entered RAIN_SNOW, reset it to NONE so the phase cannot stay stuck.
     */
    public static void finishSkippedWeather() {
        resolve();
        if (phaseMethod == null || currentPhaseMethod == null || rainSnow == null || none == null) {
            return;
        }
        try {
            Object current = currentPhaseMethod.invoke(null);
            if (current == rainSnow) {
                phaseMethod.invoke(null, none);
            }
        } catch (Throwable error) {
            reportOnce(error);
        }
    }

    private static void reportOnce(Throwable error) {
        if (failed) {
            return;
        }
        failed = true;
        System.out.println("[Aether] optional Iris/Astatine weather phase bridge disabled: " + error);
    }
}
