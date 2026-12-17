package dev.aether.fabric.effect;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.ChunkBordersModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.player.EntityPlayer;
import org.lwjgl.opengl.GL11;

/**
 * Draws the Chunk Borders lines in world space. Positions are moved by the interpolated player
 * position, because the world render hook runs in camera space.
 */
public final class ChunkBordersRenderer {

    private ChunkBordersRenderer() {
    }

    /** Draws the chunk grid around the player; does nothing when the module is off. */
    public static void render(Minecraft mc, float partialTicks) {
        AbstractModule module = AbstractModule.getModule(ChunkBordersModule.ID);
        if (module == null || !module.isEnabled() || mc.thePlayer == null) {
            return;
        }
        boolean vertical = module.boolValue("vertical", true);
        boolean feetGrid = module.boolValue("feetGrid", true);
        boolean innerLines = module.boolValue("innerLines", false);
        if (!vertical && !feetGrid && !innerLines) {
            return;
        }
        EntityPlayer player = mc.thePlayer;
        double px = player.lastTickPosX + (player.posX - player.lastTickPosX) * partialTicks;
        double py = player.lastTickPosY + (player.posY - player.lastTickPosY) * partialTicks;
        double pz = player.lastTickPosZ + (player.posZ - player.lastTickPosZ) * partialTicks;
        int pcx = (int) Math.floor(player.posX) >> 4;
        int pcz = (int) Math.floor(player.posZ) >> 4;
        int radius = Math.max(1, Math.min(4, module.intValue("radius", 2)));
        int color = module.intValue("color", 0xFF3F76E4);
        int r = color >> 16 & 255;
        int g = color >> 8 & 255;
        int b = color & 255;
        int a = color >>> 24 & 255;

        GL11.glPushMatrix();
        GL11.glDisable(GL11.GL_TEXTURE_2D);
        GL11.glEnable(GL11.GL_BLEND);
        GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
        GL11.glDisable(GL11.GL_LIGHTING);
        GL11.glLineWidth(Math.max(1, Math.min(5, module.intValue("lineWidth", 2))));
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();
        renderer.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);

        if (vertical) {
            // Vertical chunk edges on the 16-block grid.
            double bottom = -py;
            double top = 256.0D - py;
            for (int cx = pcx - radius; cx <= pcx + radius + 1; cx++) {
                for (int cz = pcz - radius; cz <= pcz + radius + 1; cz++) {
                    double x = cx * 16.0D - px;
                    double z = cz * 16.0D - pz;
                    vertex(renderer, x, bottom, z, r, g, b, a);
                    vertex(renderer, x, top, z, r, g, b, a);
                }
            }
        }

        if (feetGrid) {
            // Flat 16-block grid at the player's feet level.
            double y = Math.floor(player.posY) + 0.01D - py;
            for (int cx = pcx - radius; cx <= pcx + radius; cx++) {
                for (int cz = pcz - radius; cz <= pcz + radius; cz++) {
                    double x0 = cx * 16.0D - px;
                    double z0 = cz * 16.0D - pz;
                    double x1 = x0 + 16.0D;
                    double z1 = z0 + 16.0D;
                    line(renderer, x0, y, z0, x1, y, z0, r, g, b, a);
                    line(renderer, x1, y, z0, x1, y, z1, r, g, b, a);
                    line(renderer, x1, y, z1, x0, y, z1, r, g, b, a);
                    line(renderer, x0, y, z1, x0, y, z0, r, g, b, a);
                }
            }
        }

        if (innerLines) {
            int innerColor = module.intValue("innerColor", 0xFFFFFF00);
            int ir = innerColor >> 16 & 255;
            int ig = innerColor >> 8 & 255;
            int ib = innerColor & 255;
            int ia = innerColor >>> 24 & 255;
            double x0 = pcx * 16.0D - px;
            double z0 = pcz * 16.0D - pz;
            double x1 = x0 + 16.0D;
            double z1 = z0 + 16.0D;
            double bottom = -py;
            double top = 256.0D - py;
            // 2-block vertical divisions on the four walls of the current chunk.
            for (int offset = 2; offset < 16; offset += 2) {
                double ox = x0 + offset;
                double oz = z0 + offset;
                line(renderer, ox, bottom, z0, ox, top, z0, ir, ig, ib, ia);
                line(renderer, ox, bottom, z1, ox, top, z1, ir, ig, ib, ia);
                line(renderer, x0, bottom, oz, x0, top, oz, ir, ig, ib, ia);
                line(renderer, x1, bottom, oz, x1, top, oz, ir, ig, ib, ia);
            }
            // Horizontal rings on the same walls every 16 blocks.
            for (int y = 0; y <= 256; y += 16) {
                double wy = y - py;
                line(renderer, x0, wy, z0, x1, wy, z0, ir, ig, ib, ia);
                line(renderer, x0, wy, z1, x1, wy, z1, ir, ig, ib, ia);
                line(renderer, x0, wy, z0, x0, wy, z1, ir, ig, ib, ia);
                line(renderer, x1, wy, z0, x1, wy, z1, ir, ig, ib, ia);
            }
        }
        tessellator.draw();

        GL11.glLineWidth(1.0F);
        GL11.glEnable(GL11.GL_LIGHTING);
        GL11.glDisable(GL11.GL_BLEND);
        GL11.glEnable(GL11.GL_TEXTURE_2D);
        GL11.glPopMatrix();
    }

    private static void line(WorldRenderer renderer, double x0, double y0, double z0,
                             double x1, double y1, double z1, int r, int g, int b, int a) {
        vertex(renderer, x0, y0, z0, r, g, b, a);
        vertex(renderer, x1, y1, z1, r, g, b, a);
    }

    private static void vertex(WorldRenderer renderer, double x, double y, double z,
                               int r, int g, int b, int a) {
        renderer.pos(x, y, z).color(r, g, b, a).endVertex();
    }
}
