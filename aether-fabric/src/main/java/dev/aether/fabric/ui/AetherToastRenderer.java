package dev.aether.fabric.ui;

import dev.aether.fabric.service.NotificationService;
import dev.aether.fabric.studio.autoclip.AutoClipConfig;
import dev.aether.fabric.studio.autoclip.PendingHighlightManager;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import org.lwjgl.opengl.GL11;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Renders Aether's Graphite glassmorphism toast notifications (e.g. Studio recording / clip saved)
 * using 2x supersampled Inter typography and cached {@link DynamicTexture} quads.
 */
final class AetherToastRenderer {

    private static final int CARD_H = 28;
    private static final int MIN_W = 128;
    private static final int MAX_W = 200;
    private static final int MAX_CACHE = 8;

    private static final class CachedToast {
        final DynamicTexture tex;
        final int w;
        final int h;

        CachedToast(DynamicTexture tex, int w, int h) {
            this.tex = tex;
            this.w = w;
            this.h = h;
        }
    }

    private static final Map<String, CachedToast> CACHE =
        new LinkedHashMap<String, CachedToast>(16, 0.75F, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<String, CachedToast> eldest) {
                if (size() > MAX_CACHE) {
                    eldest.getValue().tex.deleteGlTexture();
                    return true;
                }
                return false;
            }
        };

    private AetherToastRenderer() {}

    static void render(ScaledResolution resolution) {
        long now = System.currentTimeMillis();
        PendingHighlightManager.HighlightEntry pendingHl = AutoClipConfig.instance().enabled
            ? PendingHighlightManager.instance().activePending(now) : null;
        List<NotificationService.Entry> list = NotificationService.active();
        if (list.isEmpty() && pendingHl == null) return;

        int screenW = resolution.getScaledWidth();
        boolean topPos = AutoClipConfig.instance().notificationPosition == AutoClipConfig.NotificationPosition.TOP_RIGHT;
        int y = topPos ? 10 : (resolution.getScaledHeight() - CARD_H - 12);

        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.disableAlpha();
        GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);

        StudioArt.syncTheme();
        int ss = Math.min(6, Math.max(4, resolution.getScaleFactor() * 2));
        if (pendingHl != null) {
            AutoClipConfig cfg = AutoClipConfig.instance();
            String saveKey = org.lwjgl.input.Keyboard.getKeyName(cfg.acceptKey);
            String dropKey = org.lwjgl.input.Keyboard.getKeyName(cfg.rejectKey);
            long remSec = Math.max(1L, (pendingHl.expiresEpochMs - now + 999L) / 1000L);
            String title = "Highlight: " + pendingHl.primaryLabel();
            String msg = "[" + saveKey + "] Save   [" + dropKey + "] Discard   (" + remSec + "s)";
            NotificationService.Entry synthetic = new NotificationService.Entry(
                NotificationService.Level.INFO, title, msg, pendingHl.createdEpochMs, pendingHl.expiresEpochMs + 1000L);
            CachedToast toast = getOrBuild(synthetic, ss);
            int x = screenW - toast.w - 10;
            int drawY = topPos ? 10 : y;
            drawToastQuad(toast, x, drawY, 0.96F);
            y += topPos ? (CARD_H + 6) : -(CARD_H + 6);
        }
        for (int i = list.size() - 1; i >= 0; i--) {
            NotificationService.Entry e = list.get(i);
            CachedToast toast = getOrBuild(e, ss);
            float alpha = computeAlpha(e, now);
            int x = screenW - toast.w - 10;
            drawToastQuad(toast, x, y, alpha);
            y += topPos ? (CARD_H + 6) : -(CARD_H + 6);
        }

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableAlpha();
    }

    private static void drawToastQuad(CachedToast toast, int x, int y, float alpha) {
        GlStateManager.color(1.0F, 1.0F, 1.0F, alpha);
        GlStateManager.bindTexture(toast.tex.getGlTextureId());
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_S, 0x812F);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_WRAP_T, 0x812F);

        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();
        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_TEX);
        wr.pos(x, y + toast.h, 0).tex(0, 1).endVertex();
        wr.pos(x + toast.w, y + toast.h, 0).tex(1, 1).endVertex();
        wr.pos(x + toast.w, y, 0).tex(1, 0).endVertex();
        wr.pos(x, y, 0).tex(0, 0).endVertex();
        tess.draw();
    }

    private static float computeAlpha(NotificationService.Entry e, long now) {
        long age = Math.max(0L, now - e.createdMs);
        long rem = Math.max(0L, e.expiresMs - now);
        float in = age < 180L ? (age / 180.0F) : 1.0F;
        float out = rem < 280L ? (rem / 280.0F) : 1.0F;
        return Math.max(0.05F, Math.min(1.0F, Math.min(in, out)));
    }

    private static CachedToast getOrBuild(NotificationService.Entry e, int ss) {
        String title = dev.aether.fabric.studio.CapturePrivacy.mask(e.title);
        String message = dev.aether.fabric.studio.CapturePrivacy.mask(e.message);
        String key = AetherTheme.current().name() + "|" + ss + "|" + e.level.name() + "|" + title + "|" + message;
        CachedToast cached = CACHE.get(key);
        if (cached != null) return cached;

        BufferedImage tmp = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D tg = tmp.createGraphics();
        tg.setFont(StudioArt.F_SMALL);
        FontMetrics fmTitle = tg.getFontMetrics();
        tg.setFont(StudioArt.F_TINY);
        FontMetrics fmBody = tg.getFontMetrics();
        int textW = Math.max(fmTitle.stringWidth(title), fmBody.stringWidth(message));
        tg.dispose();

        int w = Math.max(MIN_W, Math.min(MAX_W, textW + 24));
        int h = CARD_H;

        BufferedImage img = new BufferedImage(w * ss, h * ss, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0, 0, w * ss, h * ss);
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(ss, ss);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);

        int accent = e.level == NotificationService.Level.ERROR ? StudioArt.C_ERROR
            : e.level == NotificationService.Level.WARNING ? 0xFFE5C07B
            : e.level == NotificationService.Level.SUCCESS ? StudioArt.C_SUCCESS
            : StudioArt.C_ACCENT;

        // Frosted dark glass base (theme bg @ 78%)
        RoundRectangle2D.Float card = new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 12, 12);
        g.setColor(new Color((StudioArt.C_BG & 0x00FFFFFF) | 0xC8000000, true));
        g.fill(card);

        // Top-to-bottom glassmorphism highlight sheen
        g.setPaint(new GradientPaint(0, 1, new Color(0x22FFFFFF, true), 0, h - 1, new Color(0x04FFFFFF, true)));
        g.fill(card);

        // Subtle accent glow on left edge
        g.setColor(new Color((accent & 0x00FFFFFF) | 0x26000000, true));
        g.fill(new RoundRectangle2D.Float(3, 4, 9, h - 8, 6, 6));

        // Crisp glass border
        StudioArt.drawRound(g, 1, 1, w - 2, h - 2, 6, 0x38FFFFFF, 1.0F);

        // Status accent pill
        StudioArt.fillRound(g, 6, 6, 3.0F, h - 12, 1.5F, accent);

        // Compact typography
        g.setFont(StudioArt.F_SMALL);
        g.setColor(new Color(StudioArt.C_TEXT, true));
        g.drawString(StudioArt.ellipsize(g.getFontMetrics(), title, w - 20), 14, 13);

        g.setFont(StudioArt.F_TINY);
        g.setColor(new Color(StudioArt.C_TEXT_SEC, true));
        g.drawString(StudioArt.ellipsize(g.getFontMetrics(), message, w - 20), 14, 23);

        g.dispose();

        DynamicTexture dyn = new DynamicTexture(img);
        CachedToast built = new CachedToast(dyn, w, h);
        CACHE.put(key, built);
        return built;
    }
}
