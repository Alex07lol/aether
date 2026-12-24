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

    private KeyState() {
    }

    /** True on the first tick the key is down, false while it stays held. */
    public static boolean pressed(int key) {
        if (key <= Keyboard.KEY_NONE || key >= DOWN.length) {
            return false;
        }
        boolean now = Keyboard.isKeyDown(key);
        boolean edge = now && !DOWN[key];
        DOWN[key] = now;
        return edge;
    }

    /** Forgets every held key, so nothing fires the moment a screen closes. */
    public static void clear() {
        for (int i = 0; i < DOWN.length; i++) {
            DOWN[i] = i == Keyboard.KEY_RSHIFT && Keyboard.isKeyDown(i);
        }
    }

    /** The keycap name for a bind, e.g. {@code RSHIFT}; empty for {@link Keyboard#KEY_NONE}. */
    public static String name(int key) {
        return key == Keyboard.KEY_NONE ? "" : Keyboard.getKeyName(key);
    }
}
