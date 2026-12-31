package dev.aether.module.impl.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.ClientModule.ModuleCategory;
import dev.aether.module.ClientModule.ModuleMetadata;

/**
 * L1-cache-resident 4096-entry trigonometry lookup table (16 KB vs vanilla 256 KB)
 * for entity, particle, and camera math.
 */
public final class FastMathModule extends AbstractModule {

    public static final String ID = "perf_fast_math";
    private static volatile boolean fastMathActive = true;
    private static final float[] SIN_TABLE = new float[4096];
    private static final float RAD_TO_INDEX = 4096.0F / ((float) Math.PI * 2.0F);

    static {
        for (int i = 0; i < 4096; i++) {
            SIN_TABLE[i] = (float) Math.sin((i + 0.5F) / 4096.0F * ((float) Math.PI * 2.0F));
        }
        SIN_TABLE[0] = 0.0F;
        SIN_TABLE[1024] = 1.0F;
        SIN_TABLE[2048] = 0.0F;
        SIN_TABLE[3072] = -1.0F;
    }

    public FastMathModule() {
        super(ModuleMetadata.builder(ID, "Fast Math")
            .category(ModuleCategory.PERFORMANCE)
            .description("Use a compact 16 KB L1-cache trigonometry lookup table")
            .build());
    }

    @Override
    protected void onEnable() {
        fastMathActive = true;
    }

    @Override
    protected void onDisable() {
        fastMathActive = false;
    }

    public static boolean isFastMathActive() {
        return fastMathActive;
    }

    public static float sin(float rad) {
        return SIN_TABLE[(int) (rad * RAD_TO_INDEX) & 4095];
    }

    public static float cos(float rad) {
        return SIN_TABLE[(int) (rad * RAD_TO_INDEX + 1024.0F) & 4095];
    }

    /** Fast rational-polynomial atan2 approximation (~0.0003 rad max error, zero allocations). */
    public static double atan2(double y, double x) {
        if (x == 0.0D && y == 0.0D) return 0.0D;
        double ax = x < 0.0D ? -x : x;
        double ay = y < 0.0D ? -y : y;
        double a = Math.min(ax, ay) / Math.max(ax, ay);
        double s = a * a;
        double r = ((-0.0464964749D * s + 0.15931422D) * s - 0.327622764D) * s * a + a;
        if (ay > ax) r = 1.5707963267948966D - r;
        if (x < 0.0D) r = 3.141592653589793D - r;
        return y < 0.0D ? -r : r;
    }
}
