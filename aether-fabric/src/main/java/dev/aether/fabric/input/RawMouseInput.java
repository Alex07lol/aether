package dev.aether.fabric.input;

import net.java.games.input.Component;
import net.java.games.input.Controller;
import net.java.games.input.ControllerEnvironment;
import net.java.games.input.Mouse;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MouseHelper;

import java.lang.reflect.Method;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Enables OS-level raw mouse motion (bypassing Windows pointer speed and acceleration).
 * <p>
 * When running under LWJGL 3 (pylon/GLFW), enables {@code GLFW_RAW_MOUSE_MOTION} directly on the
 * game window via reflection (since compile-time classpath targets LWJGL 2) without needing
 * external JInput DLLs. Falls back to JInput only when GLFW raw mouse motion is unavailable.
 */
public final class RawMouseInput {

    private static final AtomicInteger PENDING_X = new AtomicInteger();
    private static final AtomicInteger PENDING_Y = new AtomicInteger();

    private static volatile boolean active;
    private static volatile boolean pylonMode;
    private static volatile boolean glfwMode;
    private static volatile long glfwWindow;
    private static volatile Minecraft client;
    private static Thread thread;
    private static MouseHelper previousHelper;
    private static boolean helperInstalled;
    private static volatile boolean unavailable;
    private static volatile boolean ready;
    private static volatile long lastPoll;
    private static volatile int generation;
    private static volatile boolean fastPoll;

    static boolean readerReady() {
        return ready && active && System.nanoTime() - lastPoll < 100_000_000L;
    }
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
        if (unavailable || mc == null || mc.mouseHelper == null) {
            return;
        }
        client = mc;
        dev.aether.module.AbstractModule raw = dev.aether.module.AbstractModule.getModule("raw_input");
        fastPoll = raw != null && raw.boolValue("fastPoll", false);
        if (trySetPylonRaw(true) || trySetGlfwRaw(true)) {
            active = true;
            return;
        }
        if (!helperInstalled) {
            previousHelper = mc.mouseHelper;
            mc.mouseHelper = new RawMouseHelper();
            helperInstalled = true;
        }
        active = true;
        if (thread == null) {
            try {
                thread = new Thread(new Runnable() {
                    @Override
                    public void run() {
                        pollLoop();
                    }
                }, "Aether-RawInput");
                thread.setDaemon(true);
                thread.start();
            } catch (Throwable error) {
                fail(error);
            }
        }
    }

    private static boolean initPylon() {
        if (pylonChecked) return mPylonSetRawInput != null;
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
                boolean supported = ((Boolean) mRawSupported.invoke(null)).booleanValue();
                if (!supported) return false;
                if (!glfwMode || glfwWindow != win) {
                    mSetInputMode.invoke(null, win, glfwRawMouseMotion, glfwTrue);
                    glfwWindow = win;
                    glfwMode = true;
                    System.out.println("[Aether] Enabled native GLFW raw mouse motion");
                }
            } else if (glfwMode && glfwWindow != 0L) {
                mSetInputMode.invoke(null, glfwWindow, glfwRawMouseMotion, glfwFalse);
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
        if (active) generation++;
        ready = false;
        active = false;
        if (pylonMode) {
            trySetPylonRaw(false);
        }
        if (glfwMode) {
            trySetGlfwRaw(false);
        }
        PENDING_X.set(0);
        PENDING_Y.set(0);
        if (helperInstalled && mc != null && previousHelper != null) {
            mc.mouseHelper = previousHelper;
        }
        helperInstalled = false;
        previousHelper = null;
    }

    /** @return true while the raw reader is on. */
    public static boolean isActive() {
        return active;
    }

    /** @return true when the reader could not start (missing JInput or native library). */
    public static boolean isUnavailable() {
        return unavailable;
    }

    /** Takes the movement since the last call on the X axis. */
    static int takeX() {
        return PENDING_X.getAndSet(0);
    }

    /** Takes the movement since the last call on the Y axis. Positive is down, as the device reports it. */
    static int takeY() {
        return PENDING_Y.getAndSet(0);
    }

    private static void pollLoop() {
        Mouse mouse = null;
        int seen = -1;
        while (true) {
            try {
                Minecraft mc = client;
                int current = generation;
                if (seen != current || (ready && !readerReady())) {
                    seen = current;
                    ready = false;
                    PENDING_X.set(0);
                    PENDING_Y.set(0);
                    mouse = null;
                }
                if (!active || mc == null || mc.currentScreen != null || !mc.inGameHasFocus) {
                    ready = false;
                    mouse = null;
                    PENDING_X.set(0);
                    PENDING_Y.set(0);
                    Thread.sleep(10L);
                    continue;
                }
                if (mouse == null) {
                    mouse = findMouse();
                    if (mouse == null) {
                        Thread.sleep(25L);
                        continue;
                    }
                }
                if (!mouse.poll()) {
                    ready = false;
                    PENDING_X.set(0);
                    PENDING_Y.set(0);
                    Thread.sleep(10L);
                    mouse = null;
                    continue;
                }
                float x = mouse.getX().getPollData();
                float y = mouse.getY().getPollData();
                if (!active || current != generation) continue;
                lastPoll = System.nanoTime();
                ready = true;
                if (x != 0.0F) {
                    PENDING_X.addAndGet((int) x);
                }
                if (y != 0.0F) {
                    PENDING_Y.addAndGet((int) y);
                }
                if (fastPoll) java.util.concurrent.locks.LockSupport.parkNanos(500_000L);
                else Thread.sleep(1L);
            } catch (InterruptedException stop) {
                return;
            } catch (Throwable error) {
                fail(error);
                return;
            }
        }
    }

    /** Picks the first mouse controller that reports movement, the same way Soar selects one. */
    private static Mouse findMouse() {
        Controller[] controllers = ControllerEnvironment.getDefaultEnvironment().getControllers();
        for (Controller controller : controllers) {
            if (controller.getType() != Controller.Type.MOUSE) {
                continue;
            }
            if (!controller.poll()) {
                continue;
            }
            Mouse candidate = (Mouse) controller;
            Component x = candidate.getX();
            Component y = candidate.getY();
            if (x != null && y != null && (x.getPollData() != 0.0F || y.getPollData() != 0.0F)) {
                return candidate;
            }
        }
        return null;
    }

    private static void fail(Throwable error) {
        unavailable = true;
        active = false;
        Minecraft mc = client;
        if (helperInstalled && mc != null && previousHelper != null) {
            mc.mouseHelper = previousHelper;
            helperInstalled = false;
            previousHelper = null;
        }
        if (!reported) {
            reported = true;
            System.out.println("[Aether] Raw Input is not available on this setup: " + error);
        }
    }
}
