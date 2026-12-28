package dev.aether.fabric.studio.capture;

import java.util.ArrayDeque;
import java.util.Deque;

/** Tracks GPU-owned slots until their fence signals; completion order is submission order. */
final class PboSlotRing {
    private final boolean[] busy;
    private final Deque<Integer> pending = new ArrayDeque<Integer>();
    private int next;

    PboSlotRing(int slots) {
        if (slots <= 0) throw new IllegalArgumentException("slots must be positive");
        busy = new boolean[slots];
    }

    int oldest() {
        Integer slot = pending.peekFirst();
        return slot == null ? -1 : slot;
    }

    int freeSlot() {
        for (int i = 0; i < busy.length; i++) {
            int slot = (next + i) % busy.length;
            if (!busy[slot]) return slot;
        }
        return -1;
    }

    void submit(int slot) {
        if (busy[slot]) throw new IllegalStateException("PBO slot is still busy");
        busy[slot] = true;
        pending.addLast(slot);
        next = (slot + 1) % busy.length;
    }

    void complete(int slot) {
        if (oldest() != slot || slot < 0) throw new IllegalStateException("out-of-order PBO completion");
        pending.removeFirst();
        busy[slot] = false;
    }

    void clear() {
        pending.clear();
        java.util.Arrays.fill(busy, false);
        next = 0;
    }
}
