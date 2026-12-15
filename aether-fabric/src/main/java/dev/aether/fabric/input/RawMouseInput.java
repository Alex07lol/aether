package dev.aether.fabric.input;

import net.java.games.input.Component;
import net.java.games.input.Controller;
import net.java.games.input.ControllerEnvironment;
import net.java.games.input.Mouse;
import net.minecraft.client.Minecraft;
import net.minecraft.util.MouseHelper;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * Reads the mouse as raw device deltas, without Windows pointer speed or acceleration.
 * <p>
 * LWJGL 2 has no raw mouse mode, so this polls the mouse through JInput's DirectInput backend on a
 * small daemon thread. {@link RawMouseHelper} hands the accumulated movement to the game in place
 * of {@link Mouse#getDX()}. Written for Aether; the idea comes from Soar's RawMouseHelper, but no
 * code is shared, and luka's SDL hint does not apply because Aether runs on LWJGL 2.
 */
public final class RawMouseInput {

    private static final AtomicInteger PENDING_X = new AtomicInteger();
    private static final AtomicInteger PENDING_Y = new AtomicInteger();

    private static volatile boolean active;
    private static volatile Minecraft client;
    private static Thread thread;
    private static MouseHelper previousHelper;
    private static boolean helperInstalled;
    private static boolean unavailable;
    private static boolean reported;

    private RawMouseInput() {
    }

    /** Starts reading raw deltas and swaps in {@link RawMouseHelper}. Safe to call every tick. */
    public static synchronized void enable(Minecraft mc) {
        if (unavailable || mc == null || mc.mouseHelper == null) {
            return;
        }
        client = mc;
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

    /** Stops reading, clears any pending movement and puts the vanilla helper back. */
    public static synchronized void disable(Minecraft mc) {
        active = false;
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
        while (true) {
            try {
                Minecraft mc = client;
                if (!active || mc == null || mc.currentScreen != null || !mc.inGameHasFocus) {
                    PENDING_X.set(0);
                    PENDING_Y.set(0);
                    Thread.sleep(10L);
                    continue;
                }
                if (mouse == null) {
                    mouse = findMouse();
                    if (mouse == null) {
                        Thread.sleep(250L);
                        continue;
                    }
                }
                if (!mouse.poll()) {
                    mouse = null;
                    continue;
                }
                float x = mouse.getX().getPollData();
                float y = mouse.getY().getPollData();
                if (x != 0.0F) {
                    PENDING_X.addAndGet((int) x);
                }
                if (y != 0.0F) {
                    PENDING_Y.addAndGet((int) y);
                }
                Thread.sleep(1L);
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
        if (!reported) {
            reported = true;
            System.out.println("[Aether] Raw Input is not available on this setup: " + error);
        }
    }
}
