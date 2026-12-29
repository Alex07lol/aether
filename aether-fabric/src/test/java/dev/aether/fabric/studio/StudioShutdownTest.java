package dev.aether.fabric.studio;

import java.lang.reflect.Field;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Simulate an encoder finishing slowly without a game, GPU or FFmpeg installation. */
public final class StudioShutdownTest {
    public static void main(String[] args) throws Exception {
        long budget = 128L << 20;
        if (ReplaySession.queueCapacity(3840, 2160, budget) != 3
                || ReplaySession.queueCapacity(1920, 1080, budget) != 15
                || ReplaySession.queueCapacity(1920, 1080, 32L << 20) != 3)
            throw new AssertionError("BGRA queue must reserve one encoder frame within the configured budget");
        ReplaySession session = ReplaySession.instance();
        CountDownLatch release = new CountDownLatch(1);
        Thread encoder = new Thread(() -> {
            try { release.await(); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
        encoder.setDaemon(true);
        encoder.start();
        field("videoThread").set(session, encoder);
        field("buffering").setBoolean(session, true);
        Thread stop = new Thread(session::stopBuffer);
        stop.setDaemon(true);
        try {
            stop.start();
            stop.join(1500L);
            if (stop.isAlive() || session.state() != ReplaySession.LifecycleState.FINALIZING)
                throw new AssertionError("Stopping must return before the encoder exits");
            session.stopBuffer();
            session.startBuffer(null);
            if (session.isCapturingVideo()) throw new AssertionError("Restart during finalization");
        } finally {
            release.countDown();
        }
        Thread worker = (Thread) field("finalizer").get(session);
        worker.join(TimeUnit.SECONDS.toMillis(3));
        if (worker.isAlive() || session.state() != ReplaySession.LifecycleState.IDLE)
            throw new AssertionError("Buffer cleanup did not finish");
    }

    private static Field field(String name) throws Exception {
        Field field = ReplaySession.class.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }
}
