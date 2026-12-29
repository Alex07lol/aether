package dev.aether.fabric.util;

import java.lang.reflect.Method;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared I/O executor that automatically uses Java 21+/25 Virtual Threads when running on
 * modern JVMs, with a bounded daemon pool fallback on Java 8.
 */
public final class AetherExecutors {

    private static final ExecutorService IO_EXECUTOR;
    private static final boolean VIRTUAL_THREADS;

    static {
        ExecutorService exec = null;
        boolean vt = false;
        try {
            Method factory = Executors.class.getMethod("newVirtualThreadPerTaskExecutor");
            exec = (ExecutorService) factory.invoke(null);
            vt = true;
        } catch (Throwable ignored) {
            final AtomicInteger seq = new AtomicInteger(1);
            exec = Executors.newFixedThreadPool(4, r -> {
                Thread t = new Thread(r, "Aether-IO-" + seq.getAndIncrement());
                t.setDaemon(true);
                return t;
            });
        }
        IO_EXECUTOR = exec;
        VIRTUAL_THREADS = vt;
    }

    private AetherExecutors() {}

    public static ExecutorService io() {
        return IO_EXECUTOR;
    }

    public static boolean isVirtualThreadsActive() {
        return VIRTUAL_THREADS;
    }
}
