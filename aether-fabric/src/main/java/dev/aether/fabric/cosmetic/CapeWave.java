package dev.aether.fabric.cosmetic;

/** Centre line in model pixels. Negative Z points away from the wearer after the cape rotation. */
final class CapeWave {
    static final int ROWS = 16;
    final float[] y = new float[ROWS + 1];
    final float[] z = new float[ROWS + 1];

    void update(double seconds, int speed, int strength, float movement) {
        double phase = seconds * 4.8 * speed / 100.0;
        double amplitude = Math.min(100, Math.max(0, strength)) * .016
                * (1 + .4 * Math.min(1, Math.abs(movement)));
        for (int i = 1; i <= ROWS; i++) {
            double t = i / (double) ROWS;
            // The envelope pins both the shoulder and its tangent. Keep the cloth outside the body.
            double target = -amplitude * t * t * (1 + Math.sin(phase - 6.8 * t));
            float dz = (float) Math.max(-.85, Math.min(.85, target - z[i-1]));
            z[i] = z[i-1] + dz;
            y[i] = y[i-1] + (float) Math.sqrt(1 - dz * dz);
        }
    }
}
