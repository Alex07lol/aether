package dev.aether.fabric.cosmetic;

public final class CapeWaveTest {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError("Cape wave invariant failed");
    }

    public static void main(String[] args) {
        CapeWave wave = new CapeWave();
        for (int frame = 0; frame < 600; frame++) {
            wave.update(frame / 60.0, 200, 100, 1);
            check(wave.y[0] == 0 && wave.z[0] == 0);
            for (int i = 1; i <= CapeWave.ROWS; i++) {
                float dy = wave.y[i] - wave.y[i-1];
                float dz = wave.z[i] - wave.z[i-1];
                check(wave.z[i] <= 0 && dy > 0);
                check(Math.abs(dy*dy + dz*dz - 1) < .00001);
            }
        }
        wave.update(.5, 100, 60, 0);
        float hem = wave.z[CapeWave.ROWS];
        wave.update(.25, 200, 60, 0);
        check(wave.z[CapeWave.ROWS] == hem);
        wave.update(.5, 100, 60, 1);
        check(wave.z[CapeWave.ROWS] < hem);
        wave.update(1, 100, 0, 1);
        check(wave.y[CapeWave.ROWS] == CapeWave.ROWS && wave.z[CapeWave.ROWS] == 0);
    }
}
