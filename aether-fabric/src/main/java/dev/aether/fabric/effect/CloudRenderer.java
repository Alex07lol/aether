package dev.aether.fabric.effect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.util.Vec3;

/**
 * Batched fancy cloud renderer for {@code FastCloudsModule}.
 * <p>
 * The vanilla fancy cloud pass starts and draws a new buffer for each of the 64 cloud cells in
 * each of its two passes. The geometry here matches the vanilla cloud cells, but all cells go
 * into one buffer per pass, so each pass is one draw call. In simple mode the vertical wall
 * quads are left out and only the cloud tops and bottoms are drawn.
 * <p>
 * Only vanilla render calls are used, so Astatine can translate the draw to Vulkan.
 */
public final class CloudRenderer {

    private static final ResourceLocation CLOUDS_TEXTURE =
        new ResourceLocation("textures/environment/clouds.png");
    private static final float TEX_SCALE = 0.00390625F;
    private static final float SEAM = 9.765625E-4F;

    private CloudRenderer() {
    }

    public static void renderFancy(Minecraft mc, WorldClient world, TextureManager textures,
                                   int cloudTick, float partialTicks, int pass, boolean simple) {
        if (mc == null || world == null || textures == null) {
            return;
        }
        Entity view = mc.getRenderViewEntity();
        if (view == null) {
            return;
        }

        GlStateManager.disableCull();
        float viewY = (float)(view.lastTickPosY + (view.posY - view.lastTickPosY) * (double)partialTicks);
        Tessellator tessellator = Tessellator.getInstance();
        WorldRenderer renderer = tessellator.getWorldRenderer();

        double ticks = (double)((float)cloudTick + partialTicks);
        double cloudX = (view.prevPosX + (view.posX - view.prevPosX) * (double)partialTicks
            + ticks * 0.029999999329447746D) / 12.0D;
        double cloudZ = (view.prevPosZ + (view.posZ - view.prevPosZ) * (double)partialTicks) / 12.0D
            + 0.33000001311302185D;
        float cloudY = world.provider.getCloudHeight() + dev.aether.fabric.graphics.VideoProfile.Option.HEIGHT.get() - viewY + 0.33F;

        int wrapX = MathHelper.floor_double(cloudX / 2048.0D);
        int wrapZ = MathHelper.floor_double(cloudZ / 2048.0D);
        cloudX -= (double)(wrapX * 2048);
        cloudZ -= (double)(wrapZ * 2048);

        textures.bindTexture(CLOUDS_TEXTURE);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        Vec3 colour = world.getCloudColour(partialTicks);
        float red = (float)colour.xCoord;
        float green = (float)colour.yCoord;
        float blue = (float)colour.zCoord;
        if (pass != 2) {
            float mutedRed = (red * 30.0F + green * 59.0F + blue * 11.0F) / 100.0F;
            float mutedGreen = (red * 30.0F + green * 70.0F) / 100.0F;
            float mutedBlue = (red * 30.0F + blue * 70.0F) / 100.0F;
            red = mutedRed;
            green = mutedGreen;
            blue = mutedBlue;
        }

        float wallXRed = red * 0.9F;
        float wallXGreen = green * 0.9F;
        float wallXBlue = blue * 0.9F;
        float bottomRed = red * 0.7F;
        float bottomGreen = green * 0.7F;
        float bottomBlue = blue * 0.7F;
        float wallZRed = red * 0.8F;
        float wallZGreen = green * 0.8F;
        float wallZBlue = blue * 0.8F;

        float texOffX = (float)MathHelper.floor_double(cloudX) * TEX_SCALE;
        float texOffZ = (float)MathHelper.floor_double(cloudZ) * TEX_SCALE;
        float offX = (float)(cloudX - (double)MathHelper.floor_double(cloudX));
        float offZ = (float)(cloudZ - (double)MathHelper.floor_double(cloudZ));

        GlStateManager.scale(12.0F, 1.0F, 12.0F);
        try {
            for (int depthPass = 0; depthPass < 2; depthPass++) {
                if (depthPass == 0) {
                    GlStateManager.colorMask(false, false, false, false);
                } else if (pass == 0) {
                    GlStateManager.colorMask(false, true, true, true);
                } else if (pass == 1) {
                    GlStateManager.colorMask(true, false, false, true);
                } else {
                    GlStateManager.colorMask(true, true, true, true);
                }

                renderer.begin(7, DefaultVertexFormats.POSITION_TEX_COLOR_NORMAL);
                for (int cellX = -3; cellX <= 4; cellX++) {
                    for (int cellZ = -3; cellZ <= 4; cellZ++) {
                        float originX = (float)(cellX * 8);
                        float originZ = (float)(cellZ * 8);
                        float x0 = originX - offX;
                        float z0 = originZ - offZ;
                        float u0 = originX * TEX_SCALE + texOffX;
                        float u1 = (originX + 8.0F) * TEX_SCALE + texOffX;
                        float v0 = originZ * TEX_SCALE + texOffZ;
                        float v1 = (originZ + 8.0F) * TEX_SCALE + texOffZ;

                        if (cloudY > -5.0F) {
                            vertex(renderer, x0, cloudY, z0 + 8.0F, u0, v1,
                                bottomRed, bottomGreen, bottomBlue, 0.8F, 0.0F, -1.0F, 0.0F);
                            vertex(renderer, x0 + 8.0F, cloudY, z0 + 8.0F, u1, v1,
                                bottomRed, bottomGreen, bottomBlue, 0.8F, 0.0F, -1.0F, 0.0F);
                            vertex(renderer, x0 + 8.0F, cloudY, z0, u1, v0,
                                bottomRed, bottomGreen, bottomBlue, 0.8F, 0.0F, -1.0F, 0.0F);
                            vertex(renderer, x0, cloudY, z0, u0, v0,
                                bottomRed, bottomGreen, bottomBlue, 0.8F, 0.0F, -1.0F, 0.0F);
                        }

                        if (cloudY <= 5.0F) {
                            float topY = cloudY + 4.0F - SEAM;
                            vertex(renderer, x0, topY, z0 + 8.0F, u0, v1,
                                red, green, blue, 0.8F, 0.0F, 1.0F, 0.0F);
                            vertex(renderer, x0 + 8.0F, topY, z0 + 8.0F, u1, v1,
                                red, green, blue, 0.8F, 0.0F, 1.0F, 0.0F);
                            vertex(renderer, x0 + 8.0F, topY, z0, u1, v0,
                                red, green, blue, 0.8F, 0.0F, 1.0F, 0.0F);
                            vertex(renderer, x0, topY, z0, u0, v0,
                                red, green, blue, 0.8F, 0.0F, 1.0F, 0.0F);
                        }

                        if (simple) {
                            continue;
                        }

                        if (cellX > -1) {
                            for (int slice = 0; slice < 8; slice++) {
                                float x = x0 + (float)slice;
                                float u = (originX + (float)slice + 0.5F) * TEX_SCALE + texOffX;
                                vertex(renderer, x, cloudY, z0 + 8.0F, u, v1,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, -1.0F, 0.0F, 0.0F);
                                vertex(renderer, x, cloudY + 4.0F, z0 + 8.0F, u, v1,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, -1.0F, 0.0F, 0.0F);
                                vertex(renderer, x, cloudY + 4.0F, z0, u, v0,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, -1.0F, 0.0F, 0.0F);
                                vertex(renderer, x, cloudY, z0, u, v0,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, -1.0F, 0.0F, 0.0F);
                            }
                        }

                        if (cellX <= 1) {
                            for (int slice = 0; slice < 8; slice++) {
                                float x = x0 + (float)slice + 1.0F - SEAM;
                                float u = (originX + (float)slice + 0.5F) * TEX_SCALE + texOffX;
                                vertex(renderer, x, cloudY, z0 + 8.0F, u, v1,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, 1.0F, 0.0F, 0.0F);
                                vertex(renderer, x, cloudY + 4.0F, z0 + 8.0F, u, v1,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, 1.0F, 0.0F, 0.0F);
                                vertex(renderer, x, cloudY + 4.0F, z0, u, v0,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, 1.0F, 0.0F, 0.0F);
                                vertex(renderer, x, cloudY, z0, u, v0,
                                    wallXRed, wallXGreen, wallXBlue, 0.8F, 1.0F, 0.0F, 0.0F);
                            }
                        }

                        if (cellZ > -1) {
                            for (int slice = 0; slice < 8; slice++) {
                                float z = z0 + (float)slice;
                                float v = (originZ + (float)slice + 0.5F) * TEX_SCALE + texOffZ;
                                vertex(renderer, x0, cloudY + 4.0F, z, u0, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, -1.0F);
                                vertex(renderer, x0 + 8.0F, cloudY + 4.0F, z, u1, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, -1.0F);
                                vertex(renderer, x0 + 8.0F, cloudY, z, u1, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, -1.0F);
                                vertex(renderer, x0, cloudY, z, u0, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, -1.0F);
                            }
                        }

                        if (cellZ <= 1) {
                            for (int slice = 0; slice < 8; slice++) {
                                float z = z0 + (float)slice + 1.0F - SEAM;
                                float v = (originZ + (float)slice + 0.5F) * TEX_SCALE + texOffZ;
                                vertex(renderer, x0, cloudY + 4.0F, z, u0, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, 1.0F);
                                vertex(renderer, x0 + 8.0F, cloudY + 4.0F, z, u1, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, 1.0F);
                                vertex(renderer, x0 + 8.0F, cloudY, z, u1, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, 1.0F);
                                vertex(renderer, x0, cloudY, z, u0, v,
                                    wallZRed, wallZGreen, wallZBlue, 0.8F, 0.0F, 0.0F, 1.0F);
                            }
                        }
                    }
                }
                tessellator.draw();
            }
        } finally {
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            // Leave the same anaglyph channel mask vanilla renderCloudsFancy leaves for this pass.
            if (pass == 0) {
                GlStateManager.colorMask(false, true, true, true);
            } else if (pass == 1) {
                GlStateManager.colorMask(true, false, false, true);
            } else {
                GlStateManager.colorMask(true, true, true, true);
            }
            GlStateManager.disableBlend();
            GlStateManager.enableCull();
        }
    }

    private static void vertex(WorldRenderer renderer, double x, double y, double z, double u, double v,
                               float red, float green, float blue, float alpha,
                               float nx, float ny, float nz) {
        renderer.pos(x, y, z).tex(u, v).color(red, green, blue, alpha).normal(nx, ny, nz).endVertex();
    }
}
