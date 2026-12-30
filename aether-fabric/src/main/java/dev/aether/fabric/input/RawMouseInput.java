package dev.aether.fabric.input;

import net.java.games.input.Component;
import net.java.games.input.Controller;
import net.java.games.input.ControllerEnvironment;
import net.java.games.input.Mouse;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MouseHelper;

import java.lang.reflect.Method;
import java.util.concurrent.locks.LockSupport;

/**
 * Enables OS-level raw mouse motion (bypassing Windows pointer speed and acceleration).
 * <p>
 * When running under LWJGL 3 (pylon/GLFW), enables {@code GLFW_RAW_MOUSE_MOTION} directly on the
 * game window via reflection (since compile-time classpath targets LWJGL 2) without needing
 * external JInput DLLs. Falls back to JInput only when GLFW raw mouse motion is unavailable.
 */
public final class RawMouseInput {

    // A new buffer on every activation isolates reports from an old or stalled poll.
    private static volatile RawMotion fallback;
    private static volatile boolean active;
    private static volatile boolean pylonMode;
    private static volatile boolean glfwMode;
    private static volatile long glfwWindow;
    private static volatile Minecraft client;
    private static Thread thread;
    private static volatile boolean unavailable;
    private static volatile boolean fastPoll;
    private static boolean reported;

    private static boolean pylonChecked;
    private static Object pylonDisplay;
    private static Method mPylonSetRawInput;

    private static boolean glfwChecked;
    private static Method mGetCurrentContext;
    private static Method mRawSupported;
    private static Method mSetInputMode;
    private static int glfwRawMouseMotion;
    private static int glfwTrue;
    private static int glfwFalse;

    private RawMouseInput() {
    }

    /** Enables raw mouse input. Safe to call every tick. */
    public static synchronized void enable(Minecraft mc) {
        if (mc == null || !mc.inGameHasFocus || mc.currentScreen != null || mc.mouseHelper == null) {
            disable(mc);
            return;
        }
        if (unavailable) return;
        if (pylonMode || trySetPylonRaw(true) || trySetGlfwRaw(true)) {
            fallback = null;
            active = true;
            return;
        }
        dev.aether.module.AbstractModule raw = dev.aether.module.AbstractModule.getModule("raw_input");
        fastPoll = raw != null && raw.boolValue("fastPoll", false);
        if (fallback != null && client == mc) return;
        client = mc;
        fallback = new RawMotion();
        active = true;
        if (thread == null) {
            try {
                thread = new Thread(RawMouseInput::pollLoop, "Aether-RawInput");
                thread.setDaemon(true);
                thread.start();
            } catch (Throwable error) {
                fail(error);
            }
        } else {
            LockSupport.unpark(thread);
        }
    }

    private static boolean initPylon() {
        if (pylonChecked) return pylonDisplay != null && mPylonSetRawInput != null;
        pylonChecked = true;
        try {
            Class<?> displaySdl = Class.forName("pl.tomgirl.pylon.window.DisplaySdl");
            pylonDisplay = displaySdl.getMethod("instance").invoke(null);
            mPylonSetRawInput = displaySdl.getMethod("setRawInput", boolean.class);
            return pylonDisplay != null && mPylonSetRawInput != null;
        } catch (Throwable ignored) {
            pylonDisplay = null;
            mPylonSetRawInput = null;
            return false;
        }
    }

    private static boolean trySetPylonRaw(boolean enable) {
        if (!initPylon()) return false;
        try {
            if (pylonMode != enable) {
                mPylonSetRawInput.invoke(pylonDisplay, Boolean.valueOf(enable));
                pylonMode = enable;
                if (enable) {
                    System.out.println("[Aether] Enabled native SDL3 raw mouse input (pylon)");
                }
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static boolean initGlfw() {
        if (glfwChecked) return mSetInputMode != null;
        glfwChecked = true;
        try {
            Class<?> glfw = Class.forName("org.lwjgl.glfw.GLFW");
            mGetCurrentContext = glfw.getMethod("glfwGetCurrentContext");
            mRawSupported = glfw.getMethod("glfwRawMouseMotionSupported");
            mSetInputMode = glfw.getMethod("glfwSetInputMode", long.class, int.class, int.class);
            glfwRawMouseMotion = glfw.getField("GLFW_RAW_MOUSE_MOTION").getInt(null);
            glfwTrue = glfw.getField("GLFW_TRUE").getInt(null);
            glfwFalse = glfw.getField("GLFW_FALSE").getInt(null);
            return true;
        } catch (Throwable ignored) {
            mSetInputMode = null;
            return false;
        }
    }

    private static boolean trySetGlfwRaw(boolean enable) {
        if (!initGlfw()) return false;
        try {
            long win = ((Long) mGetCurrentContext.invoke(null)).longValue();
            if (win == 0L) return false;
            if (enable) {
                if (!glfwMode || glfwWindow != win) {
                    if (!((Boolean) mRawSupported.invoke(null)).booleanValue()) return false;
                    mSetInputMode.invoke(null, win, glfwRawMouseMotion, glfwTrue);
                    glfwWindow = win;
                    glfwMode = true;
                    System.out.println("[Aether] Enabled native GLFW raw mouse motion");
                }
            } else if (glfwMode) {
                // A display recreation can invalidate the saved native handle.
                if (win == glfwWindow) mSetInputMode.invoke(null, win, glfwRawMouseMotion, glfwFalse);
                glfwMode = false;
                glfwWindow = 0L;
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    /** Stops raw mouse input and restores the vanilla mouse state. */
    public static synchronized void disable(Minecraft mc) {
        fallback = null;
        client = null;
        active = false;
        if (pylonMode) trySetPylonRaw(false);
        if (glfwMode) trySetGlfwRaw(false);
    }

    /** @return true while the raw reader is on. */
    public static boolean isActive() {
        return active;
    }

    /** @return true when the reader could not start (missing JInput or native library). */
    public static boolean isUnavailable() {
        return unavailable;
    }

    /** Called after vanilla drains LWJGL and before Freelook or the HUD reads the sample. */
    public static void applyFallback(MouseHelper helper) {
        RawMotion motion = fallback;
        if (motion == null) return;
        Minecraft mc = client;
        if (mc == null || !mc.inGameHasFocus || mc.currentScreen != null) {
            motion.reset();
            return;
        }
        if (motion.drain(System.nanoTime())) {
            helper.deltaX = motion.dx;
            helper.deltaY = motion.dy;
        }
    }

    private static void pollLoop() {
        Mouse mouse = null;
        RawMotion previous = null;
        for (;;) {
            RawMotion motion = fallback;
            if (motion == null) {
                previous = null;
                mouse = null;
                LockSupport.park();
                Thread.interrupted();
                continue;
            }
            try {
                if (previous != motion) {
                    previous = motion;
                    mouse = null;
                }
                Minecraft mc = client;
                if (mc == null || mc.currentScreen != null || !mc.inGameHasFocus) {
                    motion.reset();
                    mouse = null;
                    LockSupport.parkNanos(10_000_000L);
                    continue;
                }
                if (mouse == null) {
                    // Discard the device backlog. Vanilla owns the handoff frame.
                    mouse = findMouse();
                    if (mouse == null) LockSupport.parkNanos(10_000_000L);
                    else motion.begin(System.nanoTime());
                    continue;
                }
                if (!mouse.poll()) {
                    motion.reset();
                    mouse = null;
                    LockSupport.parkNanos(10_000_000L);
                    continue;
                }
                motion.report(mouse.getX().getPollData(), mouse.getY().getPollData(), System.nanoTime());
                Thread.interrupted();
                LockSupport.parkNanos(fastPoll ? 500_000L : 1_000_000L);
            } catch (Throwable error) {
                synchronized (RawMouseInput.class) {
                    if (motion != fallback) continue;
                    fail(error);
                    return;
                }
            }
        }
    }

    /** Prime a single relative device immediately. With multiple devices wait for movement. */
    private static Mouse findMouse() {
        Controller[] controllers = ControllerEnvironment.getDefaultEnvironment().getControllers();
        Mouse only = null;
        int count = 0;
        for (Controller controller : controllers) {
            if (!(controller instanceof Mouse) || controller.getType() != Controller.Type.MOUSE) {
                continue;
            }
            if (!controller.poll()) {
                continue;
            }
            Mouse candidate = (Mouse) controller;
            Component x = candidate.getX();
            Component y = candidate.getY();
            if (x == null || y == null || !x.isRelative() || !y.isRelative()) continue;
            if (x.getPollData() != 0.0F || y.getPollData() != 0.0F) return candidate;
            only = candidate;
            count++;
        }
        return count == 1 ? only : null;
    }

    private static void fail(Throwable error) {
        unavailable = true;
        active = false;
        fallback = null;
        client = null;
        thread = null;
        if (!reported) {
            reported = true;
            System.out.println("[Aether] Raw Input is not available on this setup: " + error);
        }
    }
}
