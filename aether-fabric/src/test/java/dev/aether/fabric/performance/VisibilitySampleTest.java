package dev.aether.fabric.performance;

public final class VisibilitySampleTest {
    public static void main(String[] args) {
        VisibilitySample s = new VisibilitySample();
        s.submit(12, 3, 1, 0, 2, 10, 20);
        if (s.hidden()) throw new AssertionError("pending");
        s.complete(true);
        if (!s.hidden() || !s.fresh(15, 3, 1, 0, 2, 10, 20)) throw new AssertionError("valid");
        if (s.fresh(17, 3, 1, 0, 2, 10, 20) || s.fresh(13, 67, 1, 0, 2, 10, 20)
                || s.fresh(13, 3, 1, 0, 2, 10, 22) || s.fresh(13, 3, 1.2, 0, 2, 10, 20))
            throw new AssertionError("stale");
        s.submit(17, 67, 1, 0, 2, 10, 20);
        if (s.hidden()) throw new AssertionError("reused slot");
    }
}
