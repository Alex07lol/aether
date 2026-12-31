package dev.aether.fabric.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.font.TextAttribute;
import java.awt.font.TextLayout;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.opengl.GL11;

/** Rasterize each distinct menu control once, at its actual framebuffer size. */
final class MenuArt {
    enum Style { SHADOW, TITLE, TRAY, CAPE, GLASS, MAIN, MODS, STUDIO, PACKS, GEAR, PERSON, CLOSE, ACCOUNT, PANEL, INPUT, ROW, MUTED, HEADING, TEXT, ON, OFF, BRAND, FOOTER, HIGHLIGHT }

    private static final Font REGULAR = loadFont("Regular");
    private static final Font MEDIUM = loadFont("Medium");
    private static final Font SEMIBOLD = loadFont("SemiBold");
    private final Map<String,Integer> cache = new LinkedHashMap<String,Integer>(64, .75f, true);

    static Font font(String weight) {
        if ("Regular".equals(weight)) return REGULAR;
        if ("Medium".equals(weight)) return MEDIUM;
        if ("SemiBold".equals(weight)) return SEMIBOLD;
        return loadFont(weight);
    }

    public static Font fontResource(String fileName, Font fallback) {
        try (InputStream in = MenuArt.class.getResourceAsStream("/assets/aether/fonts/" + fileName)) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (java.awt.FontFormatException | java.io.IOException ignored) {
            // Fall back to existing font when resource is unavailable.
        }
        return fallback != null ? fallback : new Font("SansSerif", Font.PLAIN, 12);
    }

    private static Font loadFont(String weight) {
        try (InputStream in = MenuArt.class.getResourceAsStream("/assets/aether/fonts/Inter-" + weight + ".ttf")) {
            if (in != null) return Font.createFont(Font.TRUETYPE_FONT, in);
        } catch (java.awt.FontFormatException | java.io.IOException ignored) {
            // Development resources can be absent.
        }
        return new Font("SansSerif", Font.PLAIN, 12);
    }

    void clear() {
        for (int texture : cache.values()) TextureUtil.deleteTexture(texture);
        cache.clear();
    }

    void draw(Style style, String label, boolean hover, int x, int y, int w, int h, float scale) {
        drawAccount(style, label, null, 0, hover, x, y, w, h, scale);
    }

    void drawAccount(Style style, String label, BufferedImage head, int headVersion, boolean hover, int x, int y, int w, int h, float scale) {
        if (w <= 0 || h <= 0) return;
        AetherTheme theme = AetherTheme.current();
        String key = Appearance.revision + "/" + theme.ordinal() + "/" + style + "/" + w + "/" + h + "/" + hover + "/" + label + "/" + headVersion;
        Integer texture = cache.get(key);
        if (texture == null) {
            if (cache.size() >= 80) {
                String oldest = cache.keySet().iterator().next();
                TextureUtil.deleteTexture(cache.remove(oldest));
            }
            texture = upload(paint(style, label, head, hover, w, h, scale));
            cache.put(key, texture);
        }
        blit(texture, x, y, w, h);
    }

    static int upload(BufferedImage image) {
        int id = TextureUtil.glGenTextures();
        TextureUtil.uploadTextureImage(id, image);
        GlStateManager.bindTexture(id);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        return id;
    }

    static void blit(int id, int x, int y, int w, int h) {
        GlStateManager.bindTexture(id);
        Gui.drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, w, h);
    }

    /** Premultiplied intermediate levels preserve fine edges when reducing the supplied emblem. */
    static BufferedImage reduce(BufferedImage source, int w, int h) {
        while (source.getWidth() != w || source.getHeight() != h) {
            int nextW = Math.max(w, source.getWidth() / 2);
            int nextH = Math.max(h, source.getHeight() / 2);
            BufferedImage next = new BufferedImage(nextW, nextH, BufferedImage.TYPE_INT_ARGB_PRE);
            Graphics2D g = next.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, 0, 0, nextW, nextH, null);
            g.dispose();
            source = next;
        }
        return source;
    }

    private static BufferedImage paint(Style style, String label, BufferedImage head, boolean hover, int w, int h, float scale) {
        int samples = w*(long)h > 250000 ? 1 : w*(long)h > 65000 ? 2 : 4;
        BufferedImage image = new BufferedImage(w * samples, h * samples, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = image.createGraphics();
        g.scale(samples, samples);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        boolean icon = style == Style.CAPE || style == Style.MODS || style == Style.STUDIO
            || style == Style.PACKS || style == Style.GEAR || style == Style.PERSON || style == Style.CLOSE;
        boolean row = style == Style.ROW || style == Style.ON || style == Style.OFF;
        AetherTheme theme = AetherTheme.current();
        boolean customTheme = theme != AetherTheme.GRAPHITE || !Appearance.current.surface.isEmpty() || !Appearance.current.accent.isEmpty();
        if(style==Style.SHADOW) {
            Appearance a=Appearance.current;
            for(int n=a.softness;n>=0;n--) {
                float pad=(a.softness-n)*scale;
                float arc=2*(a.radius+n+a.spread)*scale;
                g.setColor(new Color(0,0,0,a.shadow*255/100/(a.softness+1)));
                g.fill(new RoundRectangle2D.Float(pad,pad,w-2*pad,h-2*pad,arc,arc));
            }
        }
        if (style == Style.HIGHLIGHT) {
            float arc = scale*14;
            int acRgb = theme.modsAccent & 0x00FFFFFF;
            g.setColor(customTheme ? new Color(acRgb | (36 << 24), true) : new Color(29,147,255,30));
            g.fill(new RoundRectangle2D.Float(0,0,w,h,arc,arc));
            g.setColor(customTheme ? new Color(acRgb | (215 << 24), true) : new Color(68,182,255,215));
            g.setStroke(new BasicStroke(scale));
            g.draw(new RoundRectangle2D.Float(scale/2,scale/2,w-scale,h-scale,arc,arc));
        }
        if (icon || style == Style.TRAY || style == Style.GLASS || style == Style.ACCOUNT || style == Style.MAIN || style == Style.PANEL
                || style == Style.INPUT || (row && hover)) {
            float arc = Math.min(h, scale * (style == Style.TRAY ? 37 : style == Style.GLASS ? 22 : style == Style.PANEL ? 19 : row || style == Style.INPUT ? 10 : 14));
            arc *= Appearance.current.radius / 7f;
            float stroke = Math.max(1, .75f * scale);
            RoundRectangle2D frame = new RoundRectangle2D.Float(stroke/2, stroke/2, w-stroke, h-stroke, arc, arc);
            Color top, bottom;
            if (customTheme) {
                int cardRgb = theme.card & 0x00FFFFFF;
                int bgRgb = theme.bg & 0x00FFFFFF;
                int hovRgb = theme.cardHover & 0x00FFFFFF;
                int sbRgb = theme.sidebar & 0x00FFFFFF;
                top = new Color(cardRgb | (232 << 24), true);
                bottom = new Color(bgRgb | (238 << 24), true);
                if (style == Style.PANEL) {
                    top = new Color(sbRgb | (249 << 24), true);
                    bottom = new Color(bgRgb | (249 << 24), true);
                } else if (style == Style.INPUT) {
                    top = bottom = new Color(bgRgb | (225 << 24), true);
                } else if (hover) {
                    top = new Color(hovRgb | (250 << 24), true);
                    bottom = new Color(cardRgb | (250 << 24), true);
                }
                if (style == Style.GLASS) {
                    int acRgb = theme.modsAccent & 0x00FFFFFF;
                    top = hover ? new Color(acRgb | (120 << 24), true) : new Color(cardRgb | (145 << 24), true);
                    bottom = hover ? new Color(cardRgb | (180 << 24), true) : new Color(bgRgb | (150 << 24), true);
                } else if (style == Style.TRAY) {
                    top = new Color(sbRgb | (165 << 24), true);
                    bottom = new Color(bgRgb | (185 << 24), true);
                }
                g.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
            } else {
                top = new Color(15, 36, 59, 230);
                bottom = new Color(7, 21, 39, 235);
                if (style == Style.PANEL) {
                    top = new Color(13, 32, 54, 249);
                    bottom = new Color(6, 19, 35, 249);
                } else if (style == Style.INPUT) {
                    top = bottom = new Color(3, 13, 28, 220);
                } else if (hover) {
                    top = new Color(20, 61, 99, 250);
                    bottom = new Color(11, 42, 75, 250);
                }
                if (style == Style.GLASS) {
                    top = hover ? new Color(66,158,229,166) : new Color(128,182,221,92);
                    bottom = hover ? new Color(18,84,155,174) : new Color(30,65,107,110);
                    g.setPaint(new GradientPaint(0,0,top,0,h,bottom));
                } else if (style == Style.TRAY) {
                    g.setPaint(new GradientPaint(0,0,new Color(12,32,59,145),0,h,new Color(3,15,32,174)));
                } else g.setPaint(new GradientPaint(0, 0, top, 0, h, bottom));
            }
            g.setComposite(java.awt.AlphaComposite.SrcOver.derive(Appearance.current.opacity / 100f));
            g.fill(frame);
            g.setComposite(java.awt.AlphaComposite.SrcOver);
            if (!row) {
                g.setStroke(new BasicStroke(stroke));
                if (customTheme) {
                    int bdRgb = theme.border & 0x00FFFFFF;
                    int acRgb = theme.modsAccent & 0x00FFFFFF;
                    g.setColor(hover ? new Color(acRgb | (225 << 24), true) : new Color(bdRgb | (175 << 24), true));
                    if (style == Style.GLASS || style == Style.TRAY) {
                        g.setPaint(new GradientPaint(0, 0,
                            new Color((hover ? acRgb : theme.textSec & 0x00FFFFFF) | (hover ? 235 << 24 : 135 << 24), true),
                            0, h, new Color(bdRgb | (hover ? 185 << 24 : 75 << 24), true)));
                    }
                } else {
                    g.setColor(hover ? new Color(78, 178, 252, 225) : new Color(149, 196, 235, 84));
                    if (style == Style.GLASS || style == Style.TRAY)
                        g.setPaint(new GradientPaint(0,0,new Color(204,238,255,hover ? 245 : 145),
                            0,h,new Color(98,179,245,hover ? 187 : 42)));
                }
                g.draw(frame);
            }
        }

        if (icon) {
            g.translate(w / 2.0, h / 2.0);
            g.scale(scale, scale);
            icon(g, style);
        } else if (!label.isEmpty()) {
            boolean toggle = style == Style.ON || style == Style.OFF;
            float size = style == Style.TITLE ? 18f : style == Style.GLASS ? 13f : style == Style.MAIN ? 12f : style == Style.BRAND ? 14f :
                style == Style.FOOTER ? 8f : style == Style.HEADING ? 8.3f : 9.8f;
            Font font = (style == Style.TITLE || style == Style.GLASS || style == Style.MAIN || style == Style.BRAND || style == Style.HEADING ? SEMIBOLD : MEDIUM)
                .deriveFont(size * scale);
            font = Appearance.current.font(font);
            if (style == Style.BRAND) font = font.deriveFont(Collections.singletonMap(TextAttribute.TRACKING, .24f));
            TextLayout run = new TextLayout(label, font, g.getFontRenderContext());
            Rectangle2D bounds = run.getBounds();
            boolean hasHead = head != null && style == Style.ACCOUNT;
            double leftPad = hasHead ? 20 * scale : 0;
            double center = leftPad + (w - leftPad - (toggle ? 28 * scale : 0)) * .5;
            double fit = Math.min(1, ((w - leftPad - (toggle ? 28 * scale : 0)) - 8 * scale) / Math.max(1, bounds.getWidth()));
            if (hasHead) {
                int hs = Math.max(8, Math.round(15 * scale));
                int hx = Math.round(6 * scale);
                int hy = Math.round((h - hs) * .5f);
                java.awt.Shape prevClip = g.getClip();
                g.setClip(new RoundRectangle2D.Float(hx, hy, hs, hs, 3 * scale, 3 * scale));
                g.drawImage(head, hx, hy, hs, hs, null);
                g.setClip(prevClip);
            }
            g.setColor(customTheme
                ? (style == Style.MUTED || style == Style.FOOTER ? new Color(theme.textSec, true)
                    : style == Style.HEADING ? new Color(theme.modsAccent, true) : new Color(theme.text, true))
                : (style == Style.MUTED || style == Style.FOOTER ? new Color(0xa4b7cc)
                    : style == Style.HEADING ? new Color(0x83caff) : new Color(0xf3f8ff)));
            java.awt.geom.AffineTransform saved = g.getTransform();
            g.translate(center, h * .5);
            g.scale(fit, fit);
            run.draw(g, (float)-bounds.getCenterX(), (float)-bounds.getCenterY());
            g.setTransform(saved);
            if (toggle) {
                g.translate(w - scale * 27, h / 2.0);
                g.scale(scale, scale);
                g.setColor(customTheme
                    ? new Color(style == Style.ON ? theme.modsAccent : theme.toggleOff, true)
                    : (style == Style.ON ? new Color(0x158fe4) : new Color(0x42546a)));
                g.fill(new RoundRectangle2D.Float(0,-5,19,10,10,10));
                g.setColor(Color.WHITE);
                g.fill(new Ellipse2D.Float(style == Style.ON ? 10.5f : 1.5f,-3.5f,7,7));
            }
        }
        g.dispose();
        return reduce(image, w, h);
    }

    private static void icon(Graphics2D g, Style style) {
        g.setColor(new Color(0xeff7ff));
        g.setStroke(new BasicStroke(1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        switch (style) {
            case CAPE:
                Path2D cape = new Path2D.Float();
                cape.moveTo(-4,-6);
                cape.quadTo(0,-3,4,-6);
                cape.lineTo(6,6);
                cape.quadTo(3,6,0,4);
                cape.quadTo(-3,6,-6,6);
                cape.closePath();
                g.draw(cape);
                break;
            case MODS:
                for (int x : new int[]{-6,1}) for (int y : new int[]{-6,1})
                    g.fill(new RoundRectangle2D.Float(x,y,5,5,2,2));
                break;
            case STUDIO:
                g.draw(new RoundRectangle2D.Float(-6.5f,-4.2f,9.0f,8.4f,2.2f,2.2f));
                Path2D lens = new Path2D.Float();
                lens.moveTo(2.8f,-1.8f);
                lens.lineTo(6.5f,-3.6f);
                lens.lineTo(6.5f,3.6f);
                lens.lineTo(2.8f,1.8f);
                lens.closePath();
                g.draw(lens);
                break;
            case PACKS:
                Path2D layers = new Path2D.Float();
                layers.moveTo(0,-6.5); layers.lineTo(7,-3); layers.lineTo(0,.5); layers.lineTo(-7,-3); layers.closePath();
                for (int i=0; i<=3; i+=3) {
                    layers.moveTo(-7,i); layers.lineTo(0,i+3.5); layers.lineTo(7,i);
                }
                g.draw(layers);
                break;
            case GEAR:
                Area gear = new Area(new Ellipse2D.Float(-5.6f,-5.6f,11.2f,11.2f));
                for (int i=0; i<8; i++) gear.add(new Area(java.awt.geom.AffineTransform
                    .getRotateInstance(i*Math.PI/4).createTransformedShape(new RoundRectangle2D.Float(-1.3f,-7,2.6f,3,1,1))));
                gear.subtract(new Area(new Ellipse2D.Float(-2.7f,-2.7f,5.4f,5.4f)));
                g.fill(gear);
                break;
            case PERSON:
                g.draw(new Ellipse2D.Float(-2.6f,-5.6f,5.2f,5.2f));
                g.draw(new java.awt.geom.Arc2D.Float(-5.5f,1.8f,11,7.6f,0,180,java.awt.geom.Arc2D.OPEN));
                break;
            case CLOSE:
                g.drawLine(-4,-4,4,4);
                g.drawLine(-4,4,4,-4);
                break;
            default: throw new IllegalArgumentException(style.name());
        }
    }
}
