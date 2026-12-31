package dev.aether.fabric.ui;

import dev.aether.fabric.cosmetic.LocalLooks;
import dev.aether.fabric.cosmetic.WavyCapeRenderer;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Random;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ModelPlayer;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.opengl.GL11;

/** Use the game's player geometry without creating a fake world or player entity. */
final class WardrobePlayer {
    private final ModelPlayer model = new ModelPlayer(0, false);
    private int mannequin, cloak;
    private BufferedImage current;

    void release() {
        if (mannequin != 0) TextureUtil.deleteTexture(mannequin);
        if (cloak != 0) TextureUtil.deleteTexture(cloak);
        mannequin = cloak = 0;
        current = null;
    }

    private BufferedImage face;

    void setFace(BufferedImage image) {
        if (face == image) return;
        if (mannequin != 0) TextureUtil.deleteTexture(mannequin);
        mannequin = 0;
        face = image;
    }

    private int mannequin() {
        BufferedImage skin = new BufferedImage(64,64,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = skin.createGraphics();
        Random random = new Random(42);
        for (int y=0;y<64;y++) for (int x=0;x<64;x++) {
            if (y < 16 && x >= 32 || y >= 32 && y < 48 || y >= 48 && (x<16 || x>=48)) continue;
            int v = 11 + random.nextInt(11);
            g.setColor(new Color(v,v+6,v+14));
            g.fillRect(x,y,1,1);
        }
        g.setColor(new Color(0xcedff0));
        g.fillRect(40,26,16,1);
        g.fillRect(32,58,16,1);
        g.fillRect(0,31,16,1);
        g.fillRect(16,63,16,1);
        g.setColor(new Color(0xeac4af));
        g.fillRect(8,11,8,5);
        g.fillRect(6,14,12,2);
        g.setColor(new Color(0x172034));
        g.fillRect(9,12,2,1);
        g.fillRect(13,12,2,1);
        if (face != null) g.drawImage(face,8,8,8,8,null);
        g.dispose();
        int id = MenuArt.upload(skin);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_NEAREST);
        return id;
    }

    void draw(Minecraft mc, BufferedImage image, float x, float y, float scale, float angle, float swing) {
        if (current != image) {
            if (image!=null && current!=null && image.getWidth()==current.getWidth() && image.getHeight()==current.getHeight()) {
                TextureUtil.uploadTextureImageSub(cloak,image,0,0,true,false);
            } else {
                if (cloak != 0) TextureUtil.deleteTexture(cloak);
                cloak = image == null ? 0 : MenuArt.upload(image);
            }
            current = image;
        }
        GlStateManager.pushMatrix();
        try {
            GlStateManager.enableDepth();
            GlStateManager.enableAlpha();
            GlStateManager.disableCull();
            GlStateManager.translate(x, y, 150);
            // Match the horizontal axis used by Minecraft's living-entity renderer.
            GlStateManager.scale(-scale,scale,scale);
            GlStateManager.rotate(-6,1,0,0);
            GlStateManager.rotate(-angle,0,1,0);
            GlStateManager.translate(0,-8,0);
            net.minecraft.util.ResourceLocation skin = LocalLooks.SKIN.texture(mc);
            if (skin != null) {
                mc.getTextureManager().bindTexture(skin);
            } else if (mc.thePlayer == null) {
                if (mannequin == 0) mannequin = mannequin();
                GlStateManager.bindTexture(mannequin);
            } else mc.getTextureManager().bindTexture(mc.thePlayer.getLocationSkin());
            GlStateManager.color(1,1,1,1);

            model.bipedLeftArm.rotateAngleX = model.bipedRightLeg.rotateAngleX = swing;
            model.bipedRightArm.rotateAngleX = model.bipedLeftLeg.rotateAngleX = -swing;
            model.bipedHead.render(1);
            model.bipedHeadwear.render(1);
            model.bipedBody.render(1);
            model.bipedRightArm.render(1);
            model.bipedLeftArm.render(1);
            model.bipedRightLeg.render(1);
            model.bipedLeftLeg.render(1);
            LocalLooks.drawWings(mc, 1);
            if (cloak != 0) {
                GlStateManager.bindTexture(cloak);
                GlStateManager.translate(0,0,2.25f);
                GlStateManager.rotate(13 + 30*Math.abs(swing),1,0,0);
                GlStateManager.rotate(180,0,1,0);
                WavyCapeRenderer.preview(model);
            }
        } finally {
            GlStateManager.enableCull();
            GlStateManager.disableDepth();
            GlStateManager.popMatrix();
        }
    }
}
