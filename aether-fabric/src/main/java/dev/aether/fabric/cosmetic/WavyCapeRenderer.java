package dev.aether.fabric.cosmetic;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.WavyCapesModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.AbstractClientPlayer;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

/** Replaces just the final cloak mesh, after vanilla has bound the texture and applied player motion. */
public final class WavyCapeRenderer {
    // Both callers run on the render thread. Reuse one strip even in a crowded lobby.
    private static final CapeWave WAVE = new CapeWave();
    private static final long START = System.nanoTime();

    private WavyCapeRenderer() {}

    public static void preview(ModelPlayer model) {
        draw(model, 1, null, (System.nanoTime() - START) * 1e-9, 0);
    }

    public static void draw(ModelPlayer model, float scale, AbstractClientPlayer player,
                            double seconds, float movement) {
        AbstractModule mod = AbstractModule.getModule(WavyCapesModule.ID);
        if (mod == null || !mod.isEnabled() || !eligible(player, mod)) {
            model.renderCape(scale);
            return;
        }
        int strength = mod.intValue("strength", 60);
        if (strength <= 0) {
            model.renderCape(scale);
            return;
        }
        WAVE.update(seconds, mod.intValue("speed", 100), strength, movement);
        mesh(scale, player != null && player.isSneaking() ? 2 : 0);
    }

    private static boolean eligible(AbstractClientPlayer player, AbstractModule mod) {
        if (player == null) return true;
        if (player.isSpectator()) return false;
        AbstractClientPlayer self = Minecraft.getMinecraft().thePlayer;
        return player == self || (self != null && mod.boolValue("others", true)
                && player.getDistanceSqToEntity(self) <= 32 * 32);
    }

    private static void mesh(float s, int offset) {
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_NORMAL);
        float x = 5 * s, y = offset * s, z = 0;
        edge(wr, x, y, z, s, false);
        for (int i = 1; i <= CapeWave.ROWS; i++) {
            float y2 = (WAVE.y[i] + offset) * s, z2 = WAVE.z[i] * s;
            float dy = WAVE.y[i] - WAVE.y[i-1], dz = WAVE.z[i] - WAVE.z[i-1];
            // Outside and lining occupy different regions in the 64 x 32 cape atlas.
            vertex(wr, x,y,z-s,11,i,0,dz,-dy);
            vertex(wr,-x,y,z-s,1,i,0,dz,-dy);
            vertex(wr,-x,y2,z2-s,1,i+1,0,dz,-dy);
            vertex(wr, x,y2,z2-s,11,i+1,0,dz,-dy);
            vertex(wr,-x,y,z,22,i,0,-dz,dy);
            vertex(wr, x,y,z,12,i,0,-dz,dy);
            vertex(wr, x,y2,z2,12,i+1,0,-dz,dy);
            vertex(wr,-x,y2,z2,22,i+1,0,-dz,dy);
            vertex(wr, x,y,z,12,i,1,0,0);
            vertex(wr, x,y,z-s,11,i,1,0,0);
            vertex(wr, x,y2,z2-s,11,i+1,1,0,0);
            vertex(wr, x,y2,z2,12,i+1,1,0,0);
            vertex(wr,-x,y,z-s,1,i,-1,0,0);
            vertex(wr,-x,y,z,0,i,-1,0,0);
            vertex(wr,-x,y2,z2,0,i+1,-1,0,0);
            vertex(wr,-x,y2,z2-s,1,i+1,-1,0,0);
            y = y2;
            z = z2;
        }
        edge(wr, x, y, z, s, true);
        tess.draw();
    }

    private static void edge(WorldRenderer wr, float x, float y, float z, float s, boolean bottom) {
        int u = bottom ? 11 : 1, normal = bottom ? 1 : -1;
        float a = bottom ? z-s : z, b = bottom ? z : z-s;
        vertex(wr, x,y,a,u+10,0,0,normal,0);
        vertex(wr,-x,y,a,u,0,0,normal,0);
        vertex(wr,-x,y,b,u,1,0,normal,0);
        vertex(wr, x,y,b,u+10,1,0,normal,0);
    }

    private static void vertex(WorldRenderer wr, float x, float y, float z, int u, int v,
                               float nx, float ny, float nz) {
        wr.pos(x,y,z).tex(u / 64.0, v / 32.0).normal(nx,ny,nz).endVertex();
    }
}
