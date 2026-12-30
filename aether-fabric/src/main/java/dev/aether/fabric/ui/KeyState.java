package dev.aether.fabric.ui;

import org.lwjgl.input.Keyboard;

/**
 * Turns the keyboard's level state into press edges.
 * <p>
 * The client ticks twenty times a second and the keybinds are read there, so a held key would
 * fire every tick without this: a bind only triggers on the tick the key goes down.
 */
public final class KeyState {

    private static final boolean[] DOWN = new boolean[256];

    private static final boolean[] EDGE = new boolean[256];

    // Sample once so that all bindings see the same edge, including after a rebind.
    public static void beginTick() {
        boolean created = Keyboard.isCreated();
        for (int key = 1; key < DOWN.length; key++) {
            boolean now = created && Keyboard.isKeyDown(key);
            EDGE[key] = now && !DOWN[key];
            DOWN[key] = now;
        }
    }

    private KeyState() {
    }

    /** True on the first tick the key is down, false while it stays held. */
    public static boolean pressed(int key) {
        if (key <= Keyboard.KEY_NONE || key >= DOWN.length) {
            return false;
        }
        return EDGE[key];
    }

    /** Forgets every held key, so nothing fires the moment a screen closes. */
    public static void clear() {
        beginTick();
        java.util.Arrays.fill(EDGE, false);
    }

    /** The keycap name for a bind, e.g. {@code RSHIFT}; empty for {@link Keyboard#KEY_NONE}. */
    public static String name(int key) {
        return key == Keyboard.KEY_NONE ? "" : Keyboard.getKeyName(key);
    }
}
