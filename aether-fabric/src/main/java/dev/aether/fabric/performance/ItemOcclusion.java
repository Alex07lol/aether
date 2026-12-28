package dev.aether.fabric.performance;

import dev.aether.fabric.AetherFabricClient;
import dev.aether.module.impl.performance.EntityCullingModule;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.item.EntityXPOrb;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GLContext;

/** Bounded, delayed OpenGL visibility tests for distant drops and XP only. */
public final class ItemOcclusion {
    private static final Slot[] slots = new Slot[64];
    private static int frame, budget;
    private static boolean active, allocated;
    private static java.lang.ref.WeakReference<Object> world;
    private static final int[] faces = {0,1,3,2, 4,6,7,5, 0,4,5,1, 2,3,7,6, 0,2,6,4, 1,5,7,3};

    private static final class Slot {
        final int query = GL15.glGenQueries();
        final VisibilitySample result = new VisibilitySample();
        boolean pending, valid;
    }

    private ItemOcclusion() {}

    public static void begin(Entity viewer) {
        active = false;
        frame++;
        if (!EntityCullingModule.gpuEnabled() || !AetherFabricClient.isGlRendering()) {
            if (allocated) release();
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (world == null || world.get() != mc.theWorld) {
            release();
            world = new java.lang.ref.WeakReference<Object>(mc.theWorld);
        }
        if (viewer == null || viewer != mc.thePlayer || mc.gameSettings.thirdPersonView != 0
                || mc.gameSettings.anaglyph || mc.entityRenderer.isShaderActive()
                || !GLContext.getCapabilities().OpenGL15) return;
        budget = 8;
        active = true;
    }

    public static void end() { active = false; }

    public static boolean skip(Entity e, double x, double y, double z, float pitch, float yaw) {
        if (!active || (!(e instanceof EntityItem) && !(e instanceof EntityXPOrb))
                || e.hasCustomName() || e.isBurning() || x*x + y*y + z*z < 256) return false;
        int id = e.getEntityId();
        int index = id & (slots.length - 1);
        Slot s = slots[index];
        if (s == null) {
            if (budget == 0) return false;
            slots[index] = s = new Slot();
            allocated = true;
        }
        if (s.query == 0) return false;
        if (s.pending) {
            if (GL15.glGetQueryObjecti(s.query, GL15.GL_QUERY_RESULT_AVAILABLE) == 0) return false;
            s.result.complete(GL15.glGetQueryObjecti(s.query, GL15.GL_QUERY_RESULT) == 0);
            s.pending = false;
        }
        if (s.valid && s.result.fresh(frame, id, x, y, z, pitch, yaw)) return s.result.hidden();
        if (budget == 0 || !GL11.glIsEnabled(GL11.GL_DEPTH_TEST)
                || GL15.glGetQueryi(GL15.GL_SAMPLES_PASSED, GL15.GL_CURRENT_QUERY) != 0) return false;
        budget--;
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        try {
            GL11.glColorMask(false, false, false, false);
            GL11.glDepthMask(false);
            GL11.glDisable(GL11.GL_CULL_FACE);
            GL11.glDisable(GL11.GL_ALPHA_TEST);
            GL11.glDisable(GL11.GL_TEXTURE_2D);
            GL11.glDepthFunc(GL11.GL_LEQUAL);
            GL15.glBeginQuery(GL15.GL_SAMPLES_PASSED, s.query);
            try {
                GL11.glBegin(GL11.GL_QUADS);
                for (int v : faces) {
                    GL11.glVertex3d(x + ((v & 1) == 0 ? -1 : 1), y + ((v & 2) == 0 ? -1 : 1.5),
                            z + ((v & 4) == 0 ? -1 : 1));
                }
                GL11.glEnd();
            } finally {
                GL15.glEndQuery(GL15.GL_SAMPLES_PASSED);
            }
        } finally {
            GL11.glPopAttrib();
        }
        s.result.submit(frame, id, x, y, z, pitch, yaw);
        s.valid = s.pending = true;
        return false;
    }

    public static void release() {
        active = false;
        world = null;
        if (!allocated) return;
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] != null) GL15.glDeleteQueries(slots[i].query);
            slots[i] = null;
        }
        allocated = false;
    }
}
