package dev.aether.fabric.font;

import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

/**
 * Cached glyph-atlas font renderer using a single {@link DynamicTexture} per font/size
 * and {@link Tessellator} quads so it works on both OpenGL and Vulkan (Astatine) backends.
 */
public final class AetherFontRenderer {

    private static final int CHAR_START = 32;
    private static final int CHAR_END = 255;
    private static final int ATLAS_SIZE = 512;
    private static final int[] MC_COLORS = {
        0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
        0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
        0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };

    private final Glyph[] glyphs = new Glyph[CHAR_END + 1];
    private final int fontHeight;
    private DynamicTexture texture;
    private int textureId = -1;

    private static final class Glyph {
        float u0, v0, u1, v1;
        int width, height;
    }

    public AetherFontRenderer(Font awtFont) {
        BufferedImage img = new BufferedImage(ATLAS_SIZE, ATLAS_SIZE, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setFont(awtFont);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
        g.setColor(new Color(255, 255, 255, 255));

        FontMetrics fm = g.getFontMetrics();
        int ascent = fm.getAscent();
        int rowHeight = Math.max(12, fm.getHeight() + 2);
        this.fontHeight = Math.max(8, (fm.getHeight() + 1) / 2);

        int x = 2;
        int y = 2;
        for (int c = CHAR_START; c <= CHAR_END; c++) {
            char ch = (char) c;
            if (!awtFont.canDisplay(ch)) continue;
            int cw = Math.max(1, fm.charWidth(ch));
            int padW = cw + 4;
            if (x + padW >= ATLAS_SIZE) {
                x = 2;
                y += rowHeight + 2;
            }
            if (y + rowHeight >= ATLAS_SIZE) break;

            g.drawString(String.valueOf(ch), x + 1, y + ascent);
            Glyph glyph = new Glyph();
            glyph.width = Math.max(1, cw / 2);
            glyph.height = Math.max(1, rowHeight / 2);
            glyph.u0 = (float) (x + 1) / ATLAS_SIZE;
            glyph.v0 = (float) y / ATLAS_SIZE;
            glyph.u1 = (float) (x + 1 + cw) / ATLAS_SIZE;
            glyph.v1 = (float) (y + rowHeight) / ATLAS_SIZE;
            glyphs[c] = glyph;
            x += padW;
        }
        g.dispose();

        this.texture = new DynamicTexture(img);
        this.textureId = this.texture.getGlTextureId();
    }

    public int getFontHeight() {
        return fontHeight;
    }

    public int getStringWidth(String text) {
        if (text == null || text.isEmpty()) return 0;
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00A7' && i + 1 < text.length()) {
                i++;
                continue;
            }
            Glyph g = (c < glyphs.length) ? glyphs[c] : null;
            width += (g != null) ? g.width : 4;
        }
        return width;
    }

    public int drawStringWithShadow(String text, float x, float y, int color) {
        int shadowColor = ((color & 0xFCFCFC) >> 2) | (color & 0xFF000000);
        drawString(text, x + 0.5F, y + 0.5F, shadowColor);
        return drawString(text, x, y, color);
    }

    public int drawString(String text, float x, float y, int color) {
        if (text == null || text.isEmpty() || textureId < 0) return (int) x;
        int alpha = (color >>> 24) & 0xFF;
        if (alpha == 0) alpha = 255;
        int currentColor = (alpha << 24) | (color & 0x00FFFFFF);

        GlStateManager.enableBlend();
        GlStateManager.enableTexture2D();
        GlStateManager.bindTexture(textureId);

        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX_COLOR);

        float curX = x;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\u00A7' && i + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(++i));
                int idx = "0123456789abcdef".indexOf(code);
                if (idx >= 0) {
                    currentColor = (alpha << 24) | MC_COLORS[idx];
                } else if (code == 'r') {
                    currentColor = (alpha << 24) | (color & 0x00FFFFFF);
                }
                continue;
            }
            Glyph g = (c < glyphs.length) ? glyphs[c] : null;
            if (g == null) {
                curX += 4.0F;
                continue;
            }
            int r = (currentColor >> 16) & 0xFF;
            int gr = (currentColor >> 8) & 0xFF;
            int b = currentColor & 0xFF;
            int a = (currentColor >>> 24) & 0xFF;

            float x1 = curX + g.width;
            float y1 = y + g.height;
            wr.pos(curX, y1, 0.0D).tex(g.u0, g.v1).color(r, gr, b, a).endVertex();
            wr.pos(x1, y1, 0.0D).tex(g.u1, g.v1).color(r, gr, b, a).endVertex();
            wr.pos(x1, y, 0.0D).tex(g.u1, g.v0).color(r, gr, b, a).endVertex();
            wr.pos(curX, y, 0.0D).tex(g.u0, g.v0).color(r, gr, b, a).endVertex();
            curX += g.width;
        }
        tess.draw();
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        return Math.round(curX);
    }

    public void dispose() {
        if (texture != null) {
            texture.deleteGlTexture();
            texture = null;
            textureId = -1;
        }
    }
}
