package dev.aether.fabric.ui;

import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/** Draw the editor independently of the current font and corner overrides. */
final class ThemeArt {
    static final int WHITE=0xfff5f6fb, MUTED=0xffbbc2cf, LINE=0xff444b59;
    private static final Font NORMAL=MenuArt.font("Medium"), BOLD=MenuArt.font("SemiBold");
    private final Graphics2D g;

    final int accent, ink;

    ThemeArt(BufferedImage canvas,float scale,Appearance draft) {
        accent=AetherTheme.fromLabel(draft.palette).highlight(draft);
        ink=ManagerBrand.ink(accent);
        g=canvas.createGraphics();
        g.setComposite(AlphaComposite.Clear);
        g.fillRect(0,0,canvas.getWidth(),canvas.getHeight());
        g.setComposite(AlphaComposite.SrcOver);
        g.scale(scale,scale);
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        box(1,1,758,428,10,0xf611141c,0xff717889);
        line(1,33,759,33,LINE);
        line(339,33,339,384,LINE);
        line(16,384,744,384,LINE);
        line(352,64,744,64,LINE);
        line(113,10,113,24,LINE);
        ManagerBrand.draw(g);
        text("A E T H E R",42,17,68,12,WHITE,false);
        text("Theme Manager",127,17,400,15,WHITE,false);
        line(736,12,746,22,WHITE);
        line(746,12,736,22,WHITE);
        text("Live Preview",16,53,115,15,WHITE,false);
        dot(112,53,7,0xff49e683);
    }

    void finish() { g.dispose(); }
    private void color(int argb) { g.setColor(new Color(argb,true)); }
    void line(int x,int y,int x2,int y2,int col) {
        color(col);
        g.drawLine(x,y,x2,y2);
    }
    void dot(int x,int y,int d,int col) {
        color(col);
        g.fillOval(x-d/2,y-d/2,d,d);
    }
    void box(int x,int y,int w,int h,int r,int fill,int border) {
        if (fill!=0) {
            color(fill);
            g.fillRoundRect(x,y,w,h,2*r,2*r);
        }
        if (border!=0) {
            color(border);
            g.drawRoundRect(x,y,w,h,2*r,2*r);
        }
    }
    void text(String s,int x,int y,int w,int size,int col,boolean center) {
        text(s,x,y,w,(size>=13 ? BOLD : NORMAL).deriveFont((float)size),col,center);
    }
    private void text(String s,int x,int y,int w,Font font,int col,boolean center) {
        g.setFont(font);
        FontMetrics fm=g.getFontMetrics();
        String label=StudioArt.ellipsize(fm,s,w);
        color(col);
        g.drawString(label,x+(center ? (w-fm.stringWidth(label))/2 : 0),y+(fm.getAscent()-fm.getDescent())/2);
    }

    void sample(AetherTheme t,int x,int y,boolean active) {
        int sampleAccent=active ? accent : t.defaultAccent();
        box(x,y,126,102,7,0x480b0e14,active ? accent : LINE);
        box(x+14,y+16,98,58,5,t.sidebar,t.border);
        box(x+46,y+29,65,44,3,t.card,0);
        for(int i=0;i<3;i++) {
            dot(x+21+i*7,y+23,3,t.textSec);
            box(x+19,y+35+11*i,21,4,2,i==0 ? sampleAccent : t.textMuted,0);
        }
        box(x+53,y+38,47,5,2,t.textMuted,0);
        box(x+53,y+49,32,5,2,t.textMuted,0);
        box(x+89,y+60,16,8,4,sampleAccent,0);
        dot(x+101,y+64,6,ManagerBrand.ink(sampleAccent));
        text(t.label,x+4,y+88,118,12,WHITE,true);
        if(active) {
            dot(x+115,y+11,14,accent);
            line(x+112,y+11,x+114,y+13,ink);
            line(x+114,y+13,x+118,y+9,ink);
        }
    }

    void preview(Appearance a,BufferedImage image) {
        AetherTheme t=AetherTheme.fromLabel(a.palette);
        Shape old=g.getClip();
        g.clip(new RoundRectangle2D.Float(16,73,311,233,15,15));
        double fit=Math.max(311.0/image.getWidth(),233.0/image.getHeight());
        int w=(int)Math.ceil(image.getWidth()*fit), h=(int)Math.ceil(image.getHeight()*fit);
        g.drawImage(image,16+(311-w)/2,73+(233-h)/2,w,h,null);
        int row=28+4*(a.density-1), height=30+3*row, top=190-height/2;
        for(int n=a.softness;n>=0;n--) {
            int r=n+a.spread;
            box(83-r,top+3-r,177+2*r,height+2*r,a.radius+r,(a.shadow*255/100/(1+a.softness))<<24,0);
        }
        box(83,top,177,height,a.radius,t.background(a),t.border);
        text("Mods",94,top+15,100,a.font(BOLD.deriveFont(13f)),t.text,false);
        color(t.text);
        g.drawOval(235,top+10,8,8);
        line(242,top+17,246,top+21,t.text);
        String[] names={"Keystrokes","Toggle Sprint","Wavy Capes"};
        for(int i=0;i<3;i++) {
            int y=top+30+i*row;
            line(92,y,250,y,t.border);
            y+=row/2;
            text(names[i],119,y,99,a.font(NORMAL.deriveFont(10f)),t.text,false);
            box(226,y-5,21,10,5,i<2 ? t.highlight(a) : t.toggleOff,0);
            dot(i<2 ? 242 : 231,y,8,i<2 ? ink : WHITE);
            if(i==0) {
                box(94,y-5,17,10,2,0,t.text);
                for(int k=97;k<=108;k+=3) dot(k,y-1,1,t.text);
                line(99,y+2,106,y+2,t.text);
            } else if(i==1) {
                for(int k=0;k<2;k++) {
                    line(97+k*6,y-5,102+k*6,y,t.text);
                    line(102+k*6,y,97+k*6,y+5,t.text);
                }
            } else {
                color(t.text);
                for(int k=-4;k<=4;k+=4) g.draw(new java.awt.geom.CubicCurve2D.Float(
                        94,y+k,99,y+k-5,104,y+k+5,111,y+k));
            }
        }
        g.setClip(old);
        box(16,73,311,233,8,0,LINE);
        text("Accent colour",16,324,150,13,WHITE,false);
    }
}
