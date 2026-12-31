package dev.aether.fabric.studio.capture;

public final class PboSlotRingTest {
    public static void main(String[] args) {
        PboSlotRing ring = new PboSlotRing(3);
        for (int i = 0; i < 3; i++) {
            require(ring.freeSlot() == i);
            ring.submit(i);
        }
        require(ring.freeSlot() == -1);
        require(ring.oldest() == 0);
        try {
            ring.submit(0);
            throw new AssertionError("busy slot reused");
        } catch (IllegalStateException expected) {}
        ring.complete(0);
        require(ring.freeSlot() == 0);
        ring.submit(0);
        require(ring.oldest() == 1);
        ring.complete(1);
        ring.complete(2);
        ring.complete(0);
        require(ring.oldest() == -1);
        ring.clear();
        require(ring.freeSlot() == 0);
    }

    private static void require(boolean condition) {
        if (!condition) throw new AssertionError("PBO ring invariant failed");
    }
}
