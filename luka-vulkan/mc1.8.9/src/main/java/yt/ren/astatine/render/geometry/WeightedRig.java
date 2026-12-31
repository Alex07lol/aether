package yt.ren.astatine.render.geometry;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import yt.ren.astatine.render.GL;

/**
 * Local joint poses, ordered parent before child. Bind poses are local to each
 * parent. Vertex influences follow the baked quad order, four slots per vertex.
 * Instances belong to the render thread. An upload snapshots the complete pose.
 */
public final class WeightedRig {
    private final int[] parents;
    private final Matrix4f[] local, global, inverseBind;
    private final Matrix4f skin = new Matrix4f();
    private final float[] values = new float[16];
    private final int[] data;
    private final int vertices;

    public WeightedRig(int[] parents, Matrix4fc[] bind, int[] joints, float[] weights) {
        int count = parents.length;
        if (count < 1 || count > 256 || bind.length != count || joints.length != weights.length
                || weights.length == 0 || weights.length % 4 != 0 || weights.length > 65536 * 4)
            throw new IllegalArgumentException("Invalid rig dimensions");
        this.parents = parents.clone();
        local = new Matrix4f[count];
        global = new Matrix4f[count];
        inverseBind = new Matrix4f[count];
        vertices = weights.length / 4;
        data = new int[count * 32 + weights.length];
        for (int j = 0; j < count; j++) {
            if (parents[j] < -1 || parents[j] >= j) throw new IllegalArgumentException("Invalid parent");
            local[j] = new Matrix4f(bind[j]);
            global[j] = new Matrix4f();
            update(j);
            inverseBind[j] = new Matrix4f(global[j]).invert();
        }
        for (int i = 0; i < weights.length; i += 4) {
            double sum = 0;
            for (int k = i; k < i + 4; k++) {
                if (joints[k] < 0 || joints[k] >= count || !Float.isFinite(weights[k]) || weights[k] < 0)
                    throw new IllegalArgumentException("Invalid influence");
                sum += weights[k];
            }
            if (sum == 0) throw new IllegalArgumentException("Unweighted vertex");
            for (int k = i; k < i + 4; k++)
                data[count * 32 + k] = (joints[k] << 24) | (int)Math.round(weights[k] / sum * 0xffffff);
        }
    }

    public Matrix4f localPose(int joint) { return local[joint]; }
    public int vertexCount() { return vertices; }

    private void update(int j) {
        if (parents[j] < 0) global[j].set(local[j]);
        else global[parents[j]].mul(local[j], global[j]);
        if (!global[j].isAffine() || !global[j].isFinite() || Math.abs(global[j].determinant3x3()) < 1e-10f)
            throw new IllegalArgumentException("Joint pose must be finite, affine and invertible");
    }

    private void pack(int offset) {
        skin.get(values);
        for (int k = 0; k < 16; k++) data[offset + k] = Float.floatToRawIntBits(values[k]);
    }

    int[] evaluate() {
        for (int j = 0; j < parents.length; j++) {
            update(j);
            global[j].mul(inverseBind[j], skin);
            pack(j * 32);
            skin.normal();
            pack(j * 32 + 16);
        }
        return data;
    }

    public void upload() {
        evaluate();
        GL.skin(parents.length, vertices, data);
    }
}
