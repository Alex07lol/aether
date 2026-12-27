package dev.aether.fabric.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;
import java.io.InputStream;

/**
 * Shared Aether Graphite UI tokens, Inter typography, and antialiased Java2D primitives
 * matching {@link AetherModsScreen} so Studio belongs to the same visual application.
 */
final class StudioArt {

    static final int C_BG = 0xF5101216;
    static final int C_SIDEBAR = 0xFF15171C;
    static final int C_CARD = 0xFF1C1F26;
    static final int C_CARD_HOVER = 0xFF252932;
    static final int C_BORDER = 0xFF2C3039;
    static final int C_TEXT = 0xFFF0F2F5;
    static final int C_TEXT_SEC = 0xFFB0BAC8;
    static final int C_TEXT_MUTED = 0xFF929CAC;
    static final int C_ACCENT = 0xFF6495ED;
    static final int C_ERROR = 0xFFEF6464;
    static final int C_SUCCESS = 0xFF76DC91;

    static final Font F_BRAND;
    static final Font F_HEADING;
    static final Font F_TITLE;
    static final Font F_BODY;
    static final Font F_SMALL;
    static final Font F_TINY;

    static {
        Font reg = loadFont("/assets/aether/fonts/Inter-Regular.ttf", 12F);
        Font med = loadFont("/assets/aether/fonts/Inter-Medium.ttf", 12F);
        Font semi = loadFont("/assets/aether/fonts/Inter-SemiBold.ttf", 14F);
        F_BRAND = semi.deriveFont(16F);
        F_HEADING = semi.deriveFont(18F);
        F_TITLE = med.deriveFont(13F);
        F_BODY = reg.deriveFont(12F);
        F_SMALL = reg.deriveFont(11F);
        F_TINY = med.deriveFont(10F);
    }

    private StudioArt() {}

    private static Font loadFont(String path, float size) {
        try (InputStream in = StudioArt.class.getResourceAsStream(path)) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in).deriveFont(size);
        } catch (Exception ignored) {
        }
        return new Font("SansSerif", Font.PLAIN, Math.round(size));
    }

    static void fillRound(Graphics2D g, float x, float y, float w, float h, float r, int argb) {
        g.setColor(new Color(argb, true));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * 2F, r * 2F));
    }

    static void drawRound(Graphics2D g, float x, float y, float w, float h, float r, int argb, float stroke) {
        g.setColor(new Color(argb, true));
        g.setStroke(new BasicStroke(stroke));
        g.draw(new RoundRectangle2D.Float(x + stroke * 0.5F, y + stroke * 0.5F, w - stroke, h - stroke, r * 2F, r * 2F));
    }

    static void pill(Graphics2D g, float x, float y, float w, float h, float r,
                     String label, Font font, int bg, int border, int textCol) {
        fillRound(g, x, y, w, h, r, bg);
        if (border != 0) drawRound(g, x, y, w, h, r, border, 1F);
        g.setFont(font);
        FontMetrics fm = g.getFontMetrics();
        float tx = x + (w - fm.stringWidth(label)) * 0.5F;
        float ty = y + (h + fm.getAscent() - fm.getDescent()) * 0.5F;
        g.setColor(new Color(textCol, true));
        g.drawString(label, tx, ty);
    }

    static String ellipsize(FontMetrics fm, String text, int maxW) {
        if (text == null) return "";
        if (fm.stringWidth(text) <= maxW) return text;
        String dots = "...";
        int avail = Math.max(0, maxW - fm.stringWidth(dots));
        int end = text.length();
        while (end > 0 && fm.stringWidth(text.substring(0, end)) > avail) end--;
        return text.substring(0, end) + dots;
    }

    static void drawCloseIcon(Graphics2D g, float cx, float cy, int color) {
        g.setColor(new Color(color, true));
        g.setStroke(new BasicStroke(1.6F, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.drawLine(Math.round(cx - 4), Math.round(cy - 4), Math.round(cx + 4), Math.round(cy + 4));
        g.drawLine(Math.round(cx - 4), Math.round(cy + 4), Math.round(cx + 4), Math.round(cy - 4));
    }
}
