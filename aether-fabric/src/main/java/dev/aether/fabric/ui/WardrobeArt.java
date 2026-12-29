package dev.aether.fabric.ui;

import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

/** Framebuffer-scaled artwork for the compact cape picker. */
final class WardrobeArt {
    static int WHITE = 0xf3f8ff, MUTED = 0xb8cde2, BLUE = 0x29aeff, DIM = 0x7991a8;
    private static final Font NORMAL = MenuArt.font("Medium"), BOLD = MenuArt.font("SemiBold");
    private final Graphics2D g;
    private final BufferedImage canvas;

    WardrobeArt(float scale, int width, int height) {
        AetherTheme t = AetherTheme.current();
        boolean custom = t != AetherTheme.GRAPHITE;
        WHITE = custom ? (t.text & 0x00FFFFFF) : 0xf3f8ff;
        MUTED = custom ? (t.textSec & 0x00FFFFFF) : 0xb8cde2;
        BLUE = custom ? (t.modsAccent & 0x00FFFFFF) : 0x29aeff;
        DIM = custom ? (t.textMuted & 0x00FFFFFF) : 0x7991a8;

        canvas = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB_PRE);
        g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.scale(scale,scale);
        RoundRectangle2D panel = new RoundRectangle2D.Float(1,1,354,192,26,26);
        if (custom) {
            g.setPaint(new GradientPaint(0,0,new Color((t.sidebar & 0x00FFFFFF) | (242 << 24), true),
                0,194,new Color((t.bg & 0x00FFFFFF) | (242 << 24), true)));
            g.fill(panel);
            g.setColor(new Color((t.border & 0x00FFFFFF) | (200 << 24), true));
        } else {
            g.setPaint(new GradientPaint(0,0,new Color(12,33,54,238),0,194,new Color(3,15,29,235)));
            g.fill(panel);
            g.setColor(new Color(142,204,255,95));
        }
        g.draw(panel);
    }

    int finish() {
        g.dispose();
        return MenuArt.upload(canvas);
    }

    void text(String value,int x,int y,int width,int size,int color,boolean center) {
        if (value.isEmpty()) return;
        Font font = (size >= 14 ? BOLD : NORMAL).deriveFont((float)size);
        TextLayout layout = new TextLayout(value,font,g.getFontRenderContext());
        Rectangle2D bounds = layout.getBounds();
        double ratio = Math.min(1,width / Math.max(1,bounds.getWidth()));
        AffineTransform old = g.getTransform();
        g.translate(center ? x+width*.5 : x, y);
        g.scale(ratio,ratio);
        g.setColor(new Color(color));
        layout.draw(g,(float)-(center ? bounds.getCenterX() : bounds.getX()),(float)-bounds.getCenterY());
        g.setTransform(old);
    }

    void box(int x,int y,int w,int h,boolean active) {
        g.setColor(active ? new Color(7,57,102,205) : new Color(3,18,33,218));
        g.fillRoundRect(x,y,w,h,14,14);
        g.setStroke(new BasicStroke(active ? 1.15f : .8f));
        g.setColor(new Color(active ? BLUE : 0x1a4669));
        g.drawRoundRect(x,y,w,h,14,14);
    }

    void banner(BufferedImage atlas,int x,int y,boolean active) {
        RoundRectangle2D tile = new RoundRectangle2D.Float(x,y,40,64,11,11);
        if (atlas != null) {
            int u = Math.round(atlas.getWidth()/64f), v = Math.round(atlas.getHeight()/32f);
            BufferedImage face = atlas.getSubimage(u,v,Math.round(atlas.getWidth()*10/64f),atlas.getHeight()/2);
            g.setPaint(new TexturePaint(face, new Rectangle(x,y,40,64)));
            g.fill(tile);
        } else text("?",x,y+32,40,14,MUTED,true);
        g.setColor(active ? new Color(0x53caff) : new Color(168,214,255,85));
        g.setStroke(new BasicStroke(active ? 2f : .8f));
        g.draw(tile);
        if (active) {
            g.setColor(new Color(0x008ee4));
            g.fillOval(x+24,y+2,14,14);
            icon(x+31,y+9,12);
        }
    }

    void icon(int x,int y,int id) {
        g.translate(x,y);
        g.setColor(new Color(WHITE));
        g.setStroke(new BasicStroke(1.45f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
        switch(id) {
            case 0: line(-5,-5,5,5); line(-5,5,5,-5); break;
            case 1: line(2,-4,-2,0,2,4); break;
            case 2: line(-2,-4,2,0,-2,4); break;
            case 3: for (int i=-5;i<=5;i+=5) g.fill(new Ellipse2D.Float(i-1.4f,-1.4f,2.8f,2.8f)); break;
            case 11: line(-7,0,7,0);line(0,-7,0,7);break;
            case 12: line(-4,0,-1,3,5,-3);break;
        }
        g.translate(-x,-y);
    }

    private void line(int... points) {
        Path2D path = new Path2D.Float();
        path.moveTo(points[0],points[1]);
        for(int i=2;i<points.length;i+=2) path.lineTo(points[i],points[i+1]);
        g.draw(path);
    }
}
