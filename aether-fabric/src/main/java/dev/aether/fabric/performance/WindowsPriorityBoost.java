package dev.aether.fabric.performance;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.win32.StdCallLibrary;

import java.util.Locale;

/**
 * Applies Windows process and render-thread priority boost ({@code ABOVE_NORMAL_PRIORITY_CLASS})
 * via JNA {@code Kernel32} when enabled, and restores normal priority when disabled.
 */
public final class WindowsPriorityBoost {

    private static final int NORMAL_PRIORITY_CLASS = 0x00000020;
    private static final int ABOVE_NORMAL_PRIORITY_CLASS = 0x00008000;
    private static final int THREAD_PRIORITY_NORMAL = 0;
    private static final int THREAD_PRIORITY_ABOVE_NORMAL = 1;

    private static final boolean WINDOWS =
        System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");

    private static Boolean applied;
    private static volatile Kernel32 kernel32;
    private static boolean loadAttempted;

    private interface Kernel32 extends StdCallLibrary {
        Pointer GetCurrentProcess();
        Pointer GetCurrentThread();
        boolean SetPriorityClass(Pointer hProcess, int dwPriorityClass);
        boolean SetThreadPriority(Pointer hThread, int nPriority);
    }

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> sync(false), "Aether-Priority-Restore"));
    }

    private WindowsPriorityBoost() {}

    public static boolean isSupported() {
        return WINDOWS && api() != null;
    }

    public static void sync(boolean enable) {
        if (!WINDOWS) return;
        if (applied != null && applied.booleanValue() == enable) return;
        Kernel32 k = api();
        if (k == null) {
            applied = Boolean.valueOf(enable);
            return;
        }
        try {
            k.SetPriorityClass(k.GetCurrentProcess(), enable ? ABOVE_NORMAL_PRIORITY_CLASS : NORMAL_PRIORITY_CLASS);
            k.SetThreadPriority(k.GetCurrentThread(), enable ? THREAD_PRIORITY_ABOVE_NORMAL : THREAD_PRIORITY_NORMAL);
            applied = Boolean.valueOf(enable);
        } catch (Throwable ignored) {
            applied = Boolean.valueOf(enable);
        }
    }

    private static Kernel32 api() {
        if (loadAttempted) return kernel32;
        loadAttempted = true;
        if (!WINDOWS) return null;
        try {
            kernel32 = (Kernel32) Native.loadLibrary("kernel32", Kernel32.class);
        } catch (Throwable ignored) {
            kernel32 = null;
        }
        return kernel32;
    }
}
