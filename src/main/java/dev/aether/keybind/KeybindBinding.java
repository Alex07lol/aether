package dev.aether.keybind;

/**
 * One physical binding: a keyboard key or a mouse button plus optional modifiers.
 * <p>
 * Aether's modules store their key as a plain int ({@code Setting<Integer>} of type KEYBIND), which
 * cannot express a mouse button that shares a number with a key, and cannot express Ctrl+Shift+key
 * at all. This type is the model the central keybind manager works in; the numeric form is preserved
 * for the existing setting path through {@link #legacyCode()} and {@link #fromLegacy(int)} so a module
 * that still reads an int keeps working.
 * <p>
 * Minecraft-free by design: the Forge bridge translates {@code Keyboard}/{@code Mouse} state into a
 * {@link Device} and a code, and the unit tests drive the same calls without a game.
 */
public final class KeybindBinding {

    /** Where the code comes from. */
    public enum Device {
        KEYBOARD,
        MOUSE
    }

    /** The conventional "no binding" code in Minecraft; keyboard code 0 is {@code KEY_NONE}. */
    public static final int UNBOUND_CODE = 0;

    public static final KeybindBinding UNBOUND = new KeybindBinding(Device.KEYBOARD, UNBOUND_CODE, false, false, false);

    private final Device device;
    private final int code;
    private final boolean ctrl;
    private final boolean shift;
    private final boolean alt;

    public KeybindBinding(Device device, int code, boolean ctrl, boolean shift, boolean alt) {
        if (device == null) {
            throw new IllegalArgumentException("A binding needs a device.");
        }
        this.device = device;
        this.code = code;
        this.ctrl = ctrl && code != UNBOUND_CODE;
        this.shift = shift && code != UNBOUND_CODE;
        this.alt = alt && code != UNBOUND_CODE;
    }

    public static KeybindBinding keyboard(int keyCode) {
        return new KeybindBinding(Device.KEYBOARD, keyCode, false, false, false);
    }

    public static KeybindBinding mouse(int button) {
        return new KeybindBinding(Device.MOUSE, button, false, false, false);
    }

    public static KeybindBinding of(Device device, int code, boolean ctrl, boolean shift, boolean alt) {
        return new KeybindBinding(device, code, ctrl, shift, alt);
    }

    /**
     * @return the binding whose numeric code is {@code legacyCode}. Aether's existing KEYBIND
     *     settings only carry a keyboard key, so that is what is reconstructed.
     */
    public static KeybindBinding fromLegacy(int legacyCode) {
        return legacyCode == UNBOUND_CODE ? UNBOUND : keyboard(legacyCode);
    }

    public Device device() {
        return device;
    }

    public int code() {
        return code;
    }

    public boolean ctrl() {
        return ctrl;
    }

    public boolean shift() {
        return shift;
    }

    public boolean alt() {
        return alt;
    }

    public boolean isUnbound() {
        return code == UNBOUND_CODE;
    }

    /** The bare code, for the module settings that still store a single int. */
    public int legacyCode() {
        return code;
    }

    /** @return true when this binding needs no modifier at all. */
    public boolean isPlain() {
        return !ctrl && !shift && !alt;
    }

    /** True when this binding is the one currently being pressed. */
    public boolean matches(Device device, int code, boolean ctrl, boolean shift, boolean alt) {
        return !isUnbound()
            && this.device == device
            && this.code == code
            && this.ctrl == ctrl
            && this.shift == shift
            && this.alt == alt;
    }

    /**
     * @return the binding with the given modifier held or released, used by the capture path so a
     *     capture records exactly what was down when the key went down.
     */
    public KeybindBinding withModifiers(boolean ctrl, boolean shift, boolean alt) {
        return new KeybindBinding(device, code, ctrl, shift, alt);
    }

    /** The stable wire form: {@code keyboard:30:ctrl+shift}, {@code mouse:0:} or {@code unbound}. */
    public String encode() {
        if (isUnbound()) {
            return "unbound";
        }
        StringBuilder out = new StringBuilder();
        out.append(device == Device.MOUSE ? "mouse" : "keyboard").append(':').append(code).append(':');
        boolean first = true;
        if (ctrl) {
            out.append("ctrl");
            first = false;
        }
        if (shift) {
            if (!first) {
                out.append('+');
            }
            out.append("shift");
            first = false;
        }
        if (alt) {
            if (!first) {
                out.append('+');
            }
            out.append("alt");
        }
        return out.toString();
    }

    /**
     * Reads a value written by {@link #encode()} (or by the older plain-int form).
     *
     * @throws IllegalArgumentException when the text is not a binding, so a corrupt config is
     *     reported instead of silently binding something random
     */
    public static KeybindBinding decode(String text) {
        if (text == null) {
            throw new IllegalArgumentException("A binding cannot be null.");
        }
        String value = text.trim();
        if (value.isEmpty() || "unbound".equalsIgnoreCase(value)) {
            return UNBOUND;
        }
        String[] parts = value.split(":", -1);
        if (parts.length == 1) {
            // Module-era form: a bare key code.
            return fromLegacy(parseCode(parts[0]));
        }
        if (parts.length < 2) {
            throw new IllegalArgumentException("Not a keybind: " + text);
        }
        Device device = "mouse".equalsIgnoreCase(parts[0]) ? Device.MOUSE : Device.KEYBOARD;
        if (!"mouse".equalsIgnoreCase(parts[0]) && !"keyboard".equalsIgnoreCase(parts[0])) {
            throw new IllegalArgumentException("Unknown keybind device: " + parts[0]);
        }
        int code = parseCode(parts[1]);
        boolean ctrl = false;
        boolean shift = false;
        boolean alt = false;
        if (parts.length >= 3) {
            for (String modifier : parts[2].split("\\+")) {
                if (modifier.isEmpty()) {
                    continue;
                }
                if ("ctrl".equalsIgnoreCase(modifier)) {
                    ctrl = true;
                } else if ("shift".equalsIgnoreCase(modifier)) {
                    shift = true;
                } else if ("alt".equalsIgnoreCase(modifier)) {
                    alt = true;
                } else {
                    throw new IllegalArgumentException("Unknown modifier: " + modifier);
                }
            }
        }
        return new KeybindBinding(device, code, ctrl, shift, alt);
    }

    private static int parseCode(String text) {
        try {
            return Integer.parseInt(text.trim());
        } catch (NumberFormatException malformed) {
            throw new IllegalArgumentException("Not a key code: " + text);
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof KeybindBinding)) {
            return false;
        }
        KeybindBinding that = (KeybindBinding) other;
        return code == that.code && device == that.device
            && ctrl == that.ctrl && shift == that.shift && alt == that.alt;
    }

    @Override
    public int hashCode() {
        int result = device.hashCode();
        result = 31 * result + code;
        result = 31 * result + (ctrl ? 1 : 0);
        result = 31 * result + (shift ? 2 : 0);
        result = 31 * result + (alt ? 4 : 0);
        return result;
    }

    @Override
    public String toString() {
        if (isUnbound()) {
            return "Unbound";
        }
        StringBuilder out = new StringBuilder();
        if (ctrl) {
            out.append("Ctrl+");
        }
        if (shift) {
            out.append("Shift+");
        }
        if (alt) {
            out.append("Alt+");
        }
        out.append(device == Device.MOUSE ? "Mouse " : "Key ").append(code);
        return out.toString();
    }
}
