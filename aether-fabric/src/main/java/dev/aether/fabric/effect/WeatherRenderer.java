package dev.aether.fabric.effect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.biome.BiomeGenBase;

import java.util.Random;

/**
 * Cached rain and snow renderer for {@code FastWeatherModule}.
 * <p>
 * The vanilla weather pass reads the biome, precipitation height, temperature and lightmap of
 * every column in a 21x21 area on every frame. This renderer keeps those values in a small grid
 * and refreshes the grid only when the camera block changes, the radius changes, or the refresh
 * time passes. It still draws with the vanilla terrain buffer, texture and random seeds, in one
 * batch for rain and one batch for snow.
 */
public final class WeatherRenderer {

    private static final ResourceLocation RAIN_TEXTURE =
        new ResourceLocation("textures/environment/rain.png");
    private static final ResourceLocation SNOW_TEXTURE =
        new ResourceLocation("textures/environment/snow.png");

    private static final int MAX_RADIUS = 10;
    private static final int GRID = MAX_RADIUS * 2 + 1;
    private static final byte NONE = 2;
    private static final byte RAIN = 0;
    private static final byte SNOW = 1;

    private static World cachedWorld;
    private static int cachedDimension;
    private static int cachedX;
    private static int cachedY;
    private static int cachedZ;
    private static int cachedCameraY;
    private static int cachedRadius;
    private static long cachedAt;
    private static final int[] precipHeights = new int[GRID * GRID];
    private static final byte[] kinds = new byte[GRID * GRID];
    private static final int[] lights = new int[GRID * GRID];
    private static final int[] counts = new int[2];

    private WeatherRenderer() {
    }

    public static void render(Minecraft mc, Entity view, World world, Tessellator tessellator,
                              WorldRenderer renderer, int updateCount, float[] rainXCoords,
                              float[] rainYCoords, Random random, float partialTicks,
                              float rainStrength, int refreshMs) {
        if (mc == null || view == null || world == null || renderer == null || tessellator == null
            || rainStrength <= 0.0F) {
            return;
        }
        int centerX = MathHelper.floor_double(view.posX);
        int centerY = MathHelper.floor_double(view.posY);
        int centerZ = MathHelper.floor_double(view.posZ);
        double camX = view.lastTickPosX + (view.posX - view.lastTickPosX) * (double)partialTicks;
        double camY = view.lastTickPosY + (view.posY - view.lastTickPosY) * (double)partialTicks;
        double camZ = view.lastTickPosZ + (view.posZ - view.lastTickPosZ) * (double)partialTicks;
        int cameraY = MathHelper.floor_double(camY);
        int radius = dev.aether.fabric.graphics.VideoProfile.fancyRain(mc.gameSettings.fancyGraphics) ? 10 : 5;
        long refreshNanos = Math.max(50_000_000L, (long)refreshMs * 1_000_000L);
        ensureCache(world, centerX, centerY, centerZ, cameraY, radius, refreshNanos);

        mc.entityRenderer.enableLightmap();
        GlStateManager.disableCull();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.alphaFunc(516, 0.1F);
        renderer.setTranslation(-camX, -camY, -camZ);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        try {
            drawKind(RAIN, mc, world, tessellator, renderer, view, centerX, centerY, centerZ,
                radius, updateCount, rainXCoords, rainYCoords, random, partialTicks, rainStrength);
            drawKind(SNOW, mc, world, tessellator, renderer, view, centerX, centerY, centerZ,
                radius, updateCount, rainXCoords, rainYCoords, random, partialTicks, rainStrength);
        } finally {
            renderer.setTranslation(0.0D, 0.0D, 0.0D);
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.enableCull();
            GlStateManager.disableBlend();
            GlStateManager.alphaFunc(516, 0.1F);
            mc.entityRenderer.disableLightmap();
        }
    }

    private static void ensureCache(World world, int centerX, int centerY, int centerZ,
                                    int cameraY, int radius, long refreshNanos) {
        long now = System.nanoTime();
        int dimension = world.provider.getDimensionId();
        boolean rebuild = cachedWorld != world
            || cachedDimension != dimension
            || cachedX != centerX
            || cachedY != centerY
            || cachedZ != centerZ
            || cachedCameraY != cameraY
            || cachedRadius != radius
            || now - cachedAt >= refreshNanos;
        if (!rebuild) {
            return;
        }
        cachedWorld = world;
        cachedDimension = dimension;
        cachedX = centerX;
        cachedY = centerY;
        cachedZ = centerZ;
        cachedCameraY = cameraY;
        cachedRadius = radius;
        cachedAt = now;
        counts[0] = 0;
        counts[1] = 0;

        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int index = (dz + MAX_RADIUS) * GRID + (dx + MAX_RADIUS);
                int p = centerX + dx;
                int o = centerZ + dz;
                BlockPos ground = new BlockPos(p, 0, o);
                BiomeGenBase biome = world.getBiomeGenForCoords(ground);
                if (!biome.canRain() && !biome.getEnableSnow()) {
                    kinds[index] = NONE;
                    continue;
                }
                int precipitationY = world.getPrecipitationHeight(ground).getY();
                int bottom = Math.max(centerY - radius, precipitationY);
                int top = Math.max(centerY + radius, precipitationY);
                if (bottom == top) {
                    kinds[index] = NONE;
                    continue;
                }
                float temperature = biome.getFloatTemperature(new BlockPos(p, bottom, o));
                boolean isRain = world.getWorldChunkManager()
                    .getTemperatureAtHeight(temperature, precipitationY) >= 0.15F;
                int sampleY = Math.max(precipitationY, cameraY);
                precipHeights[index] = precipitationY;
                lights[index] = world.getCombinedLight(new BlockPos(p, sampleY, o), 0);
                byte kind = isRain ? RAIN : SNOW;
                kinds[index] = kind;
                counts[kind]++;
            }
        }
    }

    private static void drawKind(byte wanted, Minecraft mc, World world, Tessellator tessellator,
                                 WorldRenderer renderer, Entity view, int centerX, int centerY,
                                 int centerZ, int radius, int updateCount, float[] rainXCoords,
                                 float[] rainYCoords, Random random, float partialTicks,
                                 float rainStrength) {
        if (counts[wanted] <= 0) {
            return;
        }
        boolean started = false;
        float h = (float)updateCount + partialTicks;

        for (int dz = -radius; dz <= radius; dz++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int index = (dz + MAX_RADIUS) * GRID + (dx + MAX_RADIUS);
                if (kinds[index] != wanted) {
                    continue;
                }
                int p = centerX + dx;
                int o = centerZ + dz;
                int precipitationY = precipHeights[index];
                int bottom = Math.max(centerY - radius, precipitationY);
                int top = Math.max(centerY + radius, precipitationY);
                if (bottom == top) {
                    continue;
                }
                int coordIndex = (o - centerZ + 16) * 32 + p - centerX + 16;
                double halfX = (double)rainXCoords[coordIndex] * 0.5D;
                double halfZ = (double)rainYCoords[coordIndex] * 0.5D;
                random.setSeed((long)((p * p * 3121 + p * 45238971) ^ (o * o * 418711 + o * 13761)));

                if (!started) {
                    mc.getTextureManager().bindTexture(wanted == RAIN ? RAIN_TEXTURE : SNOW_TEXTURE);
                    renderer.begin(7, DefaultVertexFormats.PARTICLE_POSITION_TEX_COLOR_LMAP);
                    started = true;
                }

                double offsetX = (double)((float)p + 0.5F) - view.posX;
                double offsetZ = (double)((float)o + 0.5F) - view.posZ;
                float fade = MathHelper.sqrt_double(offsetX * offsetX + offsetZ * offsetZ) / (float)radius;
                int packedLight = lights[index];

                if (wanted == RAIN) {
                    int phase = (updateCount + p * p * 3121 + p * 45238971
                        + o * o * 418711 + o * 13761) & 31;
                    double y = ((double)phase + (double)partialTicks) / 32.0D
                        * (3.0D + random.nextDouble());
                    float alpha = ((1.0F - fade * fade) * 0.5F + 0.5F) * rainStrength;
                    int sky = (packedLight >> 16) & 0xFFFF;
                    int block = packedLight & 0xFFFF;
                    vertex(renderer, (double)p - halfX + 0.5D, (double)bottom,
                        (double)o - halfZ + 0.5D, 0.0D, (double)bottom * 0.25D + y, alpha, sky, block);
                    vertex(renderer, (double)p + halfX + 0.5D, (double)bottom,
                        (double)o + halfZ + 0.5D, 1.0D, (double)bottom * 0.25D + y, alpha, sky, block);
                    vertex(renderer, (double)p + halfX + 0.5D, (double)top,
                        (double)o + halfZ + 0.5D, 1.0D, (double)top * 0.25D + y, alpha, sky, block);
                    vertex(renderer, (double)p - halfX + 0.5D, (double)top,
                        (double)o - halfZ + 0.5D, 0.0D, (double)top * 0.25D + y, alpha, sky, block);
                } else {
                    double y = (double)(((float)(updateCount & 511) + partialTicks) / 512.0F);
                    double jitterU = random.nextDouble()
                        + (double)h * 0.01D * (double)((float)random.nextGaussian());
                    double jitterV = random.nextDouble()
                        + (double)(h * (float)random.nextGaussian()) * 0.001D;
                    float alpha = ((1.0F - fade * fade) * 0.3F + 0.5F) * rainStrength;
                    int lit = (packedLight * 3 + 15728880) / 4;
                    int sky = (lit >> 16) & 0xFFFF;
                    int block = lit & 0xFFFF;
                    vertex(renderer, (double)p - halfX + 0.5D, (double)bottom,
                        (double)o - halfZ + 0.5D, 0.0D + jitterU,
                        (double)bottom * 0.25D + y + jitterV, alpha, sky, block);
                    vertex(renderer, (double)p + halfX + 0.5D, (double)bottom,
                        (double)o + halfZ + 0.5D, 1.0D + jitterU,
                        (double)bottom * 0.25D + y + jitterV, alpha, sky, block);
                    vertex(renderer, (double)p + halfX + 0.5D, (double)top,
                        (double)o + halfZ + 0.5D, 1.0D + jitterU,
                        (double)top * 0.25D + y + jitterV, alpha, sky, block);
                    vertex(renderer, (double)p - halfX + 0.5D, (double)top,
                        (double)o - halfZ + 0.5D, 0.0D + jitterU,
                        (double)top * 0.25D + y + jitterV, alpha, sky, block);
                }
            }
        }
        if (started) {
            tessellator.draw();
        }
    }

    private static void vertex(WorldRenderer renderer, double x, double y, double z,
                               double u, double v, float alpha, int sky, int block) {
        renderer.pos(x, y, z).tex(u, v).color(1.0F, 1.0F, 1.0F, alpha)
            .lightmap(sky, block).endVertex();
    }
}
