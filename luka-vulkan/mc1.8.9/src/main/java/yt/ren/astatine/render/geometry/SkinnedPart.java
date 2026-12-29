package yt.ren.astatine.render.geometry;

/** Install an authored rig after constructing the model. Update localPose before rendering. */
public interface SkinnedPart {
    void astatine$bindRig(WeightedRig rig);
    void astatine$markLimb();
}
