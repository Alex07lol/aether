package dev.aether.fabric.util;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AetherExecutorsTest {
    public static void main(String[] args) throws Exception {
        if (!AetherExecutors.isVirtualThreadsActive()) {
            throw new AssertionError("Expected Java 21+/25 virtual threads to be active");
        }
        CountDownLatch done = new CountDownLatch(1);
        AtomicBoolean isVirtual = new AtomicBoolean();
        AetherExecutors.io().execute(() -> {
            try {
                Boolean res = (Boolean) Thread.class.getMethod("isVirtual").invoke(Thread.currentThread());
                isVirtual.set(Boolean.TRUE.equals(res));
            } catch (Throwable t) {
                throw new RuntimeException(t);
            } finally {
                done.countDown();
            }
        });
        if (!done.await(3, TimeUnit.SECONDS) || !isVirtual.get()) {
            throw new AssertionError("Task did not run on a Java virtual thread");
        }
        System.out.println("AetherExecutorsTest passed (virtual threads active)");
    }
}
