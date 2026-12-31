package dev.aether.fabric.graphics;

import dev.aether.fabric.AetherFabricClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.IResourceManager;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import java.io.*;
import java.util.*;

/** Overworld sky layers drawn immediately before vanilla's sun. */
public final class PackSky {
    private static volatile PackSky[] layers = new PackSky[0];
    private final SkyLayer layer;
    private final ResourceLocation texture;

    private PackSky(SkyLayer layer) {
        this.layer = layer;
        texture = new ResourceLocation(layer.path);
    }

    public static void reload(IResourceManager resources) {
        List<PackSky> found = new ArrayList<>();
        for (String root : new String[]{"optifine", "mcpatcher"}) {
            for (int i = 0; i <= 32; i++) {
                ResourceLocation key = new ResourceLocation(root + "/sky/world0/sky" + i + ".properties");
                try (InputStream in = resources.getResource(key).getInputStream()) {
                    byte[] bytes = new byte[16385];
                    int n = 0, read;
                    while (n < bytes.length && (read = in.read(bytes, n, bytes.length - n)) > 0) n += read;
                    if (n == bytes.length) continue;
                    Properties p = new Properties();
                    p.load(new ByteArrayInputStream(bytes, 0, n));
                    PackSky sky = new PackSky(new SkyLayer(p, root, i));
                    try (DataInputStream png = new DataInputStream(resources.getResource(sky.texture).getInputStream())) {
                        if (png.readLong() != 0x89504e470d0a1a0aL || png.readInt() != 13 || png.readInt() != 0x49484452) continue;
                        int width = png.readInt(), height = png.readInt();
                        if (width > 0 && width <= 8192 && height > 0 && height <= 8192) found.add(sky);
                    }
                } catch (IOException | IllegalArgumentException ignored) {
                    // Missing or malformed layers never replace the vanilla sky.
                }
            }
            if (!found.isEmpty()) break;
        }
        layers = found.toArray(new PackSky[0]);
    }

    public static void draw(TextureManager manager, float partial) {
        PackSky[] current = layers;
        if (current.length == 0 || !AetherFabricClient.isGlRendering()) return;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld == null || mc.thePlayer == null || mc.thePlayer.dimension != 0) return;
        long time = mc.theWorld.getWorldTime();
        float angle = mc.theWorld.getCelestialAngle(partial);
        float rain = mc.theWorld.getRainStrength(partial);
        float thunder = mc.theWorld.getThunderStrength(partial);
        GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_DEPTH_BUFFER_BIT);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.rotate(-angle * 360.0F, 1.0F, 0.0F, 0.0F);
            GlStateManager.enableTexture2D();
            GlStateManager.disableAlpha();
            GlStateManager.disableCull();
            GlStateManager.disableFog();
            GlStateManager.depthMask(false);
            for (PackSky sky : current) {
                SkyLayer l = sky.layer;
                float a = l.opacity(time, rain, thunder);
                if (a <= .001F) continue;
                manager.bindTexture(sky.texture);
                GlStateManager.enableBlend();
                GlStateManager.color(1.0F, 1.0F, 1.0F, a);
                switch (l.blend) {
                    case "replace":
                        GlStateManager.disableBlend();
                        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
                        break;
                    case "alpha":
                        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
                        break;
                    case "multiply":
                        GlStateManager.color(a, a, a, a);
                        GlStateManager.tryBlendFuncSeparate(GL11.GL_DST_COLOR, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
                        break;
                    case "dodge":
                    case "screen":
                        GlStateManager.color(a, a, a, 1.0F);
                        GlStateManager.tryBlendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_COLOR, 1, 0);
                        break;
                    default:
                        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, 1, 0);
                }
                GlStateManager.pushMatrix();
                try {
                    double cycles = Math.floorDiv(time - 6000L, 24000L) + (double)angle;
                    GlStateManager.rotate((float)((cycles * l.speed % 1) * 360), l.x, l.y, l.z);
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
                    GlStateManager.rotate(-90.0F, 0.0F, 0.0F, 1.0F);
                    face(4);
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F); face(1);
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F); face(0);
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F); face(5);
                    GlStateManager.rotate(90.0F, 1.0F, 0.0F, 0.0F);
                    GlStateManager.rotate(90.0F, 0.0F, 0.0F, 1.0F); face(2);
                    GlStateManager.rotate(180.0F, 0.0F, 0.0F, 1.0F); face(3);
                } finally {
                    GlStateManager.popMatrix();
                }
            }
        } finally {
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE, 1, 0);
            GlStateManager.popMatrix();
            GL11.glPopAttrib();
        }
    }

    private static void face(int index) {
        float u = index % 3 / 3F, v = index / 3 * .5F;
        GL11.glBegin(GL11.GL_QUADS);
        GL11.glTexCoord2f(u, v + .5F); GL11.glVertex3f(-100, -100, -100);
        GL11.glTexCoord2f(u, v); GL11.glVertex3f(-100, -100, 100);
        GL11.glTexCoord2f(u + 1F/3, v); GL11.glVertex3f(100, -100, 100);
        GL11.glTexCoord2f(u + 1F/3, v + .5F); GL11.glVertex3f(100, -100, -100);
        GL11.glEnd();
    }
}
