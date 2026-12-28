package dev.aether.fabric.graphics;

/** Trim only connected edges of a full, axis-aligned cube face. Never edit a shared baked quad. */
public final class GlassEdges {
    private GlassEdges() {}

    // Three low bits identify the axes spanning the face. Keep custom/non-cube models intact.
    public static int axes(int[] data) {
        if (data == null || data.length != 28) return 0;
        int seen = 0, first = 0, mask = 0;
        for (int vertex = 0; vertex < 28; vertex += 7) {
            int corner = 0;
            for (int axis = 0; axis < 3; axis++) {
                float coordinate = Float.intBitsToFloat(data[vertex + axis]);
                if (coordinate == 1F) corner |= 1 << axis;
                else if (coordinate != 0F) return 0;
            }
            if ((seen & (1 << corner)) != 0) return 0;
            seen |= 1 << corner;
            if (vertex == 0) first = corner;
            mask |= first ^ corner;
        }
        return Integer.bitCount(mask) == 2 ? mask : 0;
    }

    /** Edge bits ordered -X,+X,-Y,+Y,-Z,+Z. UV orientation follows the baked vertices. */
    public static int[] trim(int[] data, int edges, float inset) {
        if (edges == 0) return data;
        int[] result = data.clone();
        for (int v = 0; v < 28; v += 7) {
            float u = Float.intBitsToFloat(data[v + 4]), t = Float.intBitsToFloat(data[v + 5]);
            float du = 0, dt = 0;
            for (int other = 0; other < 28; other += 7) {
                int axis = -1;
                for (int k = 0; k < 3; k++) {
                    if (data[v + k] == data[other + k]) continue;
                    if (axis != -1) { axis = -1; break; }
                    axis = k;
                }
                if (axis < 0) continue;
                int side = Float.intBitsToFloat(data[v + axis]) == 0 ? 0 : 1;
                if ((edges & (1 << (axis * 2 + side))) == 0) continue;
                du += (Float.intBitsToFloat(data[other + 4]) - u) * inset;
                dt += (Float.intBitsToFloat(data[other + 5]) - t) * inset;
            }
            result[v + 4] = Float.floatToRawIntBits(u + du);
            result[v + 5] = Float.floatToRawIntBits(t + dt);
        }
        return result;
    }
}
