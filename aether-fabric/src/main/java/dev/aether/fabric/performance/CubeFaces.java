package dev.aether.fabric.performance;

import dev.aether.fabric.graphics.GlassEdges;

/** A full unit face in Minecraft's DOWN, UP, NORTH, SOUTH, WEST, EAST order. */
public final class CubeFaces {
    private CubeFaces() {}

    public static boolean matches(int[] data, int face) {
        if (face < 0 || face > 5) return false;
        int axis = face < 2 ? 1 : face < 4 ? 2 : 0;
        if (GlassEdges.axes(data) != (7 ^ (1 << axis))) return false;
        if (Float.intBitsToFloat(data[axis]) != (face & 1)) return false;
        for (int i=0; i<28; i+=7) {
            if ((data[i+3] >>> 24) != 255) return false;
            int next = (i + 7) % 28;
            int diff = 0;
            for (int k=0; k<3; k++) if (data[i+k] != data[next+k]) diff++;
            if (diff != 1) return false;
        }
        return true;
    }
}
