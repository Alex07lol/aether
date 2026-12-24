package dev.aether.fabric.effect;

import net.minecraft.client.Minecraft;
import org.lwjgl.input.Mouse;

import java.util.ArrayDeque;

/**
 * Click counter for the HUD CPS readout. Clicks are recorded from mouse press events rather
 * than polled once per frame, and clicks made while a GUI screen is open are ignored, matching
 * CloudClient's CpsHelper behavior.
 */
public final class CpsCounter {

    private static final long WINDOW_MS = 1000L;
    private static final ArrayDeque<Long> LEFT = new ArrayDeque<Long>();
    private static final ArrayDeque<Long> RIGHT = new ArrayDeque<Long>();
    private static boolean rightDown;

    private CpsCounter() {
    }

    public static void leftClick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen != null) {
            return;
        }
        long now = System.currentTimeMillis();
        LEFT.addLast(Long.valueOf(now));
        prune(LEFT, now);
    }

    public static void rightClick() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc != null && mc.currentScreen != null) {
            return;
        }
        if (rightDown) {
            return;
        }
        rightDown = true;
        long now = System.currentTimeMillis();
        RIGHT.addLast(Long.valueOf(now));
        prune(RIGHT, now);
    }

    /** Called once per client tick after mouse events have been processed. */
    public static void pollButtons() {
        if (!Mouse.isCreated()) {
            rightDown = false;
            return;
        }
        if (!Mouse.isButtonDown(1)) {
            rightDown = false;
        }
    }

    public static int left() {
        long now = System.currentTimeMillis();
        prune(LEFT, now);
        return LEFT.size();
    }

    public static int right() {
        long now = System.currentTimeMillis();
        prune(RIGHT, now);
        return RIGHT.size();
    }

    private static void prune(ArrayDeque<Long> clicks, long now) {
        while (!clicks.isEmpty() && clicks.peekFirst().longValue() + WINDOW_MS < now) {
            clicks.removeFirst();
        }
    }
}
