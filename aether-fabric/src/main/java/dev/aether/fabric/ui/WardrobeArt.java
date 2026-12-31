package dev.aether.fabric.ui;

import java.awt.*;
import java.awt.font.TextLayout;
import java.awt.geom.*;
import java.awt.image.BufferedImage;

/** Framebuffer-scaled artwork for the appearance manager. */
final class WardrobeArt {
    static int WHITE = 0xf3f8ff, MUTED = 0xbcc2d0, DIM = 0x7991a8;
    private static final Font NORMAL = MenuArt.font("Medium"), BOLD = MenuArt.font("SemiBold");
    private final int accent;
    private final Graphics2D g;
    private final BufferedImage canvas;

    WardrobeArt(float scale, int width, int height) {
        AetherTheme t = AetherTheme.current();
        boolean custom = t != AetherTheme.GRAPHITE;
        WHITE = custom ? (t.text & 0x00FFFFFF) : 0xf3f8ff;
        MUTED = custom ? (t.textSec & 0x00FFFFFF) : 0xbcc2d0;
        accent = t.modsAccent;
        DIM = custom ? (t.textMuted & 0x00FFFFFF) : 0x7991a8;

        canvas = new BufferedImage(width,height,BufferedImage.TYPE_INT_ARGB_PRE);
        g = canvas.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.scale(scale,scale);
        RoundRectangle2D panel = new RoundRectangle2D.Float(1,1,742,426,18,18);
        int top = custom ? t.sidebar : 0x191c26, bottom = custom ? t.bg : 0x0c0e15;
        g.setPaint(new GradientPaint(0,0,new Color((top & 0xffffff) | 0xf2000000,true),
                0,428,new Color((bottom & 0xffffff) | 0xf8000000,true)));
        g.fill(panel);
        g.setClip(panel);
        g.clipRect(0,34,282,394);
        g.setPaint(new RadialGradientPaint(141,200,212,new float[]{0,1},
                new Color[]{new Color(121,148,180,98),new Color(65,76,95,0)}));
        g.fillRect(0,34,282,394);
        g.setColor(new Color(0,0,0,75));
        g.fillOval(75,342,132,13);
        g.setClip(null);
        g.setStroke(new BasicStroke(.65f));
        g.setColor(new Color(185,199,222,90));
        g.draw(panel);
        g.drawLine(1,34,743,34);
        g.drawLine(282,34,282,427);
        g.drawLine(298,70,728,70);
        g.drawLine(298,370,728,370);
        g.drawLine(111,11,111,23);
        ManagerBrand.draw(g);
        text("A E T H E R",45,17,55,12,WHITE,false);
        text("Appearance Manager",126,17,420,14,WHITE,false);
        icon(724,17,0);
    }

    void tab(String label,int x,boolean selected) {
        text(label,x,53,68,13,selected ? WHITE : MUTED,true);
        if (selected) {
            g.setColor(new Color(accent));
            g.fillRoundRect(x+12,68,44,2,2,2);
        }
    }

    void toggle(boolean enabled) {
        g.setColor(new Color(enabled ? accent : DIM));
        g.fillRoundRect(686,389,40,20,20,20);
        g.setColor(new Color(ManagerBrand.ink(enabled ? accent : DIM)));
        g.fillOval(enabled ? 708 : 688,391,16,16);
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
        g.setColor(active ? new Color(255,255,255,14) : new Color(255,255,255,5));
        g.fillRoundRect(x,y,w,h,14,14);
        g.setStroke(new BasicStroke(active ? 1.15f : .8f));
        g.setColor(new Color(active ? accent : 0x424957));
        g.drawRoundRect(x,y,w,h,14,14);
    }

    void tile(BufferedImage image, String label, int x, int y, boolean active, boolean cape) {
        box(x,y,136,132,active);
        if (image != null) {
            AffineTransform before = g.getTransform();
            if (cape) {
                int u = Math.round(image.getWidth()/64f), v = Math.round(image.getHeight()/32f);
                g.translate(x+39,y+9);
                g.shear(-.035,.07);
                g.setColor(new Color(0,0,0,110));
                g.fillRect(3,3,60,96);
                g.drawImage(image,0,0,60,96,u,v,u+Math.round(image.getWidth()*10/64f),
                        v+image.getHeight()/2,null);
            } else {
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                if (image.getWidth() == image.getHeight()) {
                    g.drawImage(image,x+35,y+23,x+101,y+89,8,8,16,16,null);
                    g.drawImage(image,x+32,y+20,x+104,y+92,40,8,48,16,null);
                } else g.drawImage(image,x+12,y+28,112,56,null);
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            }
            g.setTransform(before);
        } else text(cape ? "Invalid cape" : "Default", x,y+56,136,12,MUTED,true);
        text(label,x+8,y+118,120,13,WHITE,true);
        if (active) {
            g.setColor(new Color(accent));
            g.fillOval(x+114,y+6,16,16);
            icon(x+122,y+14,12);
        }
    }

    void icon(int x,int y,int id) {
        g.translate(x,y);
        g.setColor(new Color(id==12 ? ManagerBrand.ink(accent) : WHITE));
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
