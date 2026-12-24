package dev.aether.launcher;

/**
 * Safe mode is the "something is broken, let me in" path.
 * <p>
 * The launcher passes {@link #FLAG} on the command line; the client reads {@link #PROPERTY} and,
 * when set, skips loading the saved configuration and skips writing it back. That is what makes it
 * possible to recover from a module that crashes on startup or a layout that cannot be rendered.
 */
public final class SafeMode {

    /** System property the client reads to decide whether it is in safe mode. */
    public static final String PROPERTY = "aether.safeMode";
    /** The flag the launcher adds to the JVM command line. */
    public static final String FLAG = "-D" + PROPERTY + "=true";

    private SafeMode() {
    }

    /** @return true when the JVM was started with safe mode requested. */
    public static boolean isRequested() {
        return Boolean.getBoolean(PROPERTY);
    }
}
