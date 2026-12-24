package dev.aether.fabric.performance;

/** Implemented by the EntityLivingBase mixin for Entity Tick Cull. */
public interface TickCullAccess {
    int aether$drawnPass();

    void aether$setDrawnPass(int pass);

    void aether$cheapTick();

    boolean aether$hasRecentHit();
}
