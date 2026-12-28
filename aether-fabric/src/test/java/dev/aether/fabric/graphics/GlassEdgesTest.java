package dev.aether.fabric.graphics;

public final class GlassEdgesTest {
    private static int bits(float v) { return Float.floatToRawIntBits(v); }

    public static void main(String[] args) {
        for (int normal = 0; normal < 3; normal++) {
            int[] quad = new int[28];
            int a = (normal + 1) % 3, b = (normal + 2) % 3;
            for (int i = 0; i < 4; i++) {
                quad[i * 7 + a] = bits(i & 1);
                quad[i * 7 + b] = bits(i >> 1);
                quad[i * 7 + 4] = bits(1 - (i >> 1));
                quad[i * 7 + 5] = bits(i & 1);
                quad[i * 7 + 3] = -1;
            }
            if (GlassEdges.axes(quad) != (7 ^ (1 << normal))) throw new AssertionError("face");
            if (GlassEdges.trim(quad, 0, .125F) != quad) throw new AssertionError("no edges");
            int[] out = GlassEdges.trim(quad, (1 << (2*a)) | (2 << (2*b)), .125F);
            if (out[5] != bits(.125F) || out[4] != bits(1) || out[18] != bits(.125F)
                    || out[19] != bits(.125F) || out[12] != bits(1) || out[3] != -1
                    || quad[5] != 0 || quad[18] != 0) throw new AssertionError("rotated UV or shared data");
            quad[a] = bits(.5F);
            if (GlassEdges.axes(quad) != 0) throw new AssertionError("partial model");
        }
    }
}
