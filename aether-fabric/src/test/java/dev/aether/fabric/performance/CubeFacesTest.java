package dev.aether.fabric.performance;

public final class CubeFacesTest {
    public static void main(String[] args) {
        for (int face=0; face<6; face++) {
            int[] data = new int[28];
            int axis = face < 2 ? 1 : face < 4 ? 2 : 0;
            for (int i=0; i<4; i++) {
                data[7*i+axis] = Float.floatToIntBits(face & 1);
                data[7*i+(axis+1)%3] = Float.floatToIntBits(i == 1 || i == 2 ? 1 : 0);
                data[7*i+(axis+2)%3] = Float.floatToIntBits(i >= 2 ? 1 : 0);
                data[7*i+3] = -1;
            }
            if (!CubeFaces.matches(data,face) || CubeFaces.matches(data,face^1)) throw new AssertionError("axis");
            data[3] = 0x77ffffff;
            if (CubeFaces.matches(data,face)) throw new AssertionError("alpha");
            data[3] = -1;
            data[axis] = Float.floatToIntBits(.5F);
            if (CubeFaces.matches(data,face)) throw new AssertionError("partial");
        }
        if (CubeFaces.matches(new int[32],0)) throw new AssertionError("custom format");
    }
}
