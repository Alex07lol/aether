package dev.aether.fabric.graphics;

public final class CtmUv {
    private CtmUv() {}

    public static boolean inside(int[] data, float left, float right, float top, float bottom) {
        for (int i = 4; i < 28; i += 7) {
            float u = Float.intBitsToFloat(data[i]), v = Float.intBitsToFloat(data[i+1]);
            if (!(u >= left && u <= right && v >= top && v <= bottom)) return false;
        }
        return true;
    }

    public static int[] map(int[] data, float left, float right, float top, float bottom) {
        float u0 = Float.POSITIVE_INFINITY, u1 = Float.NEGATIVE_INFINITY;
        float v0 = u0, v1 = u1;
        for (int i = 4; i < 28; i += 7) {
            float u = Float.intBitsToFloat(data[i]), v = Float.intBitsToFloat(data[i+1]);
            u0 = Math.min(u0,u); u1 = Math.max(u1,u);
            v0 = Math.min(v0,v); v1 = Math.max(v1,v);
        }
        if (!(u1 > u0 && v1 > v0)) return data;
        int[] out = data.clone();
        for (int i = 4; i < 28; i += 7) {
            float u = Float.intBitsToFloat(data[i]), v = Float.intBitsToFloat(data[i+1]);
            if ((u != u0 && u != u1) || (v != v0 && v != v1)) return data;
            out[i] = Float.floatToRawIntBits(u == u0 ? left : right);
            out[i+1] = Float.floatToRawIntBits(v == v0 ? top : bottom);
        }
        return out;
    }
}
