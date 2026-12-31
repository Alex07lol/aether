package dev.aether.fabric.performance;

public final class ChunkWorkTest {
    public static void main(String[] args) {
        ChunkWorkPolicy p = new ChunkWorkPolicy();
        if (p.available()) throw new AssertionError("default");
        p.begin(1);
        if (p.offer(-6, 70, 4, -32, 64, 0)) throw new AssertionError("near negative edge");
        if (!p.offer(-5, 70, 4, -32, 64, 0)) throw new AssertionError("eligible");
        if (p.offer(0, 90, 0, 0, 0, 0)) throw new AssertionError("cap");
        p.begin(99);
        for (int i = 0; i < 8; i++) if (!p.offer(0, 90, 0, 0, 0, 0)) throw new AssertionError("reset");
        if (p.available()) throw new AssertionError("hard limit");
        p.begin(0);
        if (p.available()) throw new AssertionError("disabled");
    }
}
