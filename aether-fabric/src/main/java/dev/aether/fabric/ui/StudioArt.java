package dev.aether.fabric.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;

/**
 * Shared Aether Graphite UI tokens, Inter typography, and antialiased Java2D primitives
 * matching {@link AetherModsScreen} so Studio belongs to the same visual application.
 */
final class StudioArt {

    static int C_BG = 0xF5101216;
    static int C_SIDEBAR = 0xFF15171C;
    static int C_CARD = 0xFF1C1F26;
    static int C_CARD_HOVER = 0xFF252932;
    static int C_BORDER = 0xFF2C3039;
    static int C_TEXT = 0xFFF0F2F5;
    static int C_TEXT_SEC = 0xFFB0BAC8;
    static int C_TEXT_MUTED = 0xFF929CAC;
    static int C_ACCENT = 0xFF6495ED;
    static int C_ERROR = 0xFFEF6464;
    static int C_SUCCESS = 0xFF76DC91;

    static void syncTheme() {
        AetherTheme t = AetherTheme.current();
        C_BG = t.bg;
        C_SIDEBAR = t.sidebar;
        C_CARD = t.card;
        C_CARD_HOVER = t.cardHover;
        C_BORDER = t.border;
        C_TEXT = t.text;
        C_TEXT_SEC = t.textSec;
        C_TEXT_MUTED = t.textMuted;
        C_ACCENT = t.accent;
        C_ERROR = t.error;
        C_SUCCESS = t.success;
    }

    static Font F_BRAND;
    static Font F_HEADING;
    static Font F_TITLE;
    static Font F_BODY;
    static Font F_SMALL;
    static Font F_TINY;

    static { refreshFonts(); }
    static void refreshFonts() {
        Font reg = MenuArt.fontResource("PlusJakartaSans-Regular.ttf", MenuArt.font("Regular"));
        Font med = MenuArt.fontResource("PlusJakartaSans-Medium.ttf", MenuArt.font("Medium"));
        Font display = MenuArt.fontResource("Tektur-SemiBold.ttf", MenuArt.font("SemiBold"));
        F_BRAND = Appearance.current.font(display.deriveFont(16F));
        F_HEADING = Appearance.current.font(display.deriveFont(18F));
        F_TITLE = Appearance.current.font(med.deriveFont(13F));
        F_BODY = Appearance.current.font(reg.deriveFont(12F));
        F_SMALL = Appearance.current.font(reg.deriveFont(11F));
        F_TINY = Appearance.current.font(med.deriveFont(10F));
    }

    private StudioArt() {}

    static void fillRound(Graphics2D g, float x, float y, float w, float h, float r, int argb) {
        g.setColor(new Color(argb, true));
        g.fill(new RoundRectangle2D.Float(x, y, w, h, r * Appearance.current.radius / 3.5F, r * Appearance.current.radius / 3.5F));
    }

    static void drawRound(Graphics2D g, float x, float y, float w, float h, float r, int argb, float stroke) {
        g.setColor(new Color(argb, true));
        g.setStroke(new BasicStroke(stroke));
        g.draw(new RoundRectangle2D.Float(x + stroke * 0.5F, y + stroke * 0.5F, w - stroke, h - stroke, r * Appearance.current.radius / 3.5F, r * Appearance.current.radius / 3.5F));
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
