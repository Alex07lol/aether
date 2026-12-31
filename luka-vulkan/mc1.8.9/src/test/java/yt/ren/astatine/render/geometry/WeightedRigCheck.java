package yt.ren.astatine.render.geometry;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/** Standalone, no game or Vulkan device required. */
public final class WeightedRigCheck {
    private static void near(float actual, float expected) {
        if (!(Math.abs(actual - expected) < 1e-5f)) throw new AssertionError(actual + " != " + expected);
    }

    private static void reject(Runnable operation) {
        try { operation.run(); }
        catch (IllegalArgumentException expected) { return; }
        throw new AssertionError("Invalid rig accepted");
    }

    @org.junit.Test
    public void evaluatesHierarchyAndRejectsInvalidInputs() {
        Matrix4fc[] bind = {new Matrix4f(), new Matrix4f().translation(1,0,0),
                new Matrix4f().translation(2,0,0), new Matrix4f().translation(3,0,0)};
        int[] parents = {-1,0,1,2}, ids = {0,1,2,3};
        WeightedRig rig = new WeightedRig(parents, bind, ids, new float[]{1,2,3,4});
        int[] words = rig.evaluate();
        for (int j = 0; j < 4; ++j)
            for (int i = 0; i < 16; ++i) near(Float.intBitsToFloat(words[j*32+i]), i%5 == 0 ? 1 : 0);
        for (int j = 0; j < 4; ++j) rig.localPose(j).translate(1,0,0);
        words = rig.evaluate();
        float x = 0;
        for (int j = 0; j < 4; ++j) {
            int packed = words[128+j];
            if (packed >>> 24 != j) throw new AssertionError("Index");
            x += ((packed & 0xffffff) / 16777215f) * Float.intBitsToFloat(words[j*32+12]);
        }
        near(x, 3);
        rig.localPose(0).scale(2,3,4);
        near(Float.intBitsToFloat(rig.evaluate()[16]), 0.5f);
        reject(() -> new WeightedRig(parents, bind, ids, new float[4]));
        reject(() -> new WeightedRig(parents, bind, ids, new float[]{1,2,Float.NaN,4}));
        reject(() -> new WeightedRig(new int[]{1,0,1,2}, bind, ids, new float[]{1,1,1,1}));
        reject(() -> new WeightedRig(parents, bind, new int[]{0,1,2,4}, new float[]{1,1,1,1}));
        rig.localPose(2).scale(0);
        reject(rig::evaluate);
    }
}
