package dev.aether.fabric.cosmetic;

import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.util.Random;

/** Original banner patterns shared by the wardrobe and the vanilla cloak layer. */
final class CapePatterns {
    private CapePatterns() {}

    static BufferedImage atlas(String id) {
        BufferedImage face = new BufferedImage(160, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = face.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Random rng = new Random(id.hashCode());
        boolean frost = id.equals("frost"), aurora = id.equals("aurora"), pixel = id.equals("pixel");
        boolean red = id.equals("crimson"), violet = id.equals("void"), gold = id.equals("relic");
        Color accent = new Color(red ? 0xf12030 : violet ? 0x9157ff : gold ? 0xfbb447 : 0x148efb);
        g.setPaint(new GradientPaint(0,0,new Color(0x030c1a),130,256,accent.darker().darker()));
        g.fillRect(0,0,160,256);
        if (frost || aurora || pixel) {
            int sky = pixel ? 0x251747 : frost ? 0x07162e : 0x020830;
            int horizon = pixel ? 0xff713e : frost ? 0x63adf9 : 0x047c93;
            g.setPaint(new GradientPaint(0,0,new Color(sky),0,160,new Color(horizon)));
            g.fillRect(0,0,160,256);
            for (int i=0;i<90;i++) {
                g.setColor(new Color(255,255,255,rng.nextInt(160)));
                g.fillRect(rng.nextInt(160),rng.nextInt(140),2,2);
            }
            if (aurora) {
                for (int x=0;x<160;x++) {
                    float y=(float)(112 - .32*x + 15*Math.sin(x*.055));
                    g.setPaint(new GradientPaint(x,y-68,new Color(37,45,255,0),x,y,new Color(27,255,197,140+rng.nextInt(115))));
                    g.fillRect(x,(int)y-70,1,71);
                }
            }
            if (pixel) {
                g.setColor(new Color(0xffe492));
                g.fillOval(47,101,66,66);
            }
            for (int i=0;i<4;i++) {
                g.setColor(new Color(pixel ? 90-i*22 : 12, pixel ? 36-i*9 : 60-i*16, 104-i*18));
                int y=135+i*27;
                g.fillPolygon(new int[]{0,30,69,105,160,160,0},new int[]{y,y+13,y+30,y+6,y-12,256,256},7);
            }
            if (frost) {
                g.setColor(new Color(0xd7efff));
                g.fillPolygon(new int[]{0,80,160,80}, new int[]{186,74,192,139},4);
                g.setColor(new Color(0x3a86d7));
                g.fillPolygon(new int[]{0,80,60,82,160,73},new int[]{190,89,139,119,194,150},6);
            }
        } else if (gold) {
            g.setColor(new Color(0x321d16));
            g.fillRect(0,0,160,256);
            g.setColor(accent);
            g.setStroke(new BasicStroke(4));
            g.drawRect(7,7,146,242);
            for (int x : new int[]{7,129}) for (int y : new int[]{7,225}) g.drawRect(x,y,24,24);
            g.fillRect(75,160,10,38);
            g.fillRect(68,198,24,10);
            g.fillPolygon(new int[]{42,60,100,118,118,98,62,42},new int[]{168,152,152,168,180,165,165,180},8);
            g.setColor(new Color(0xffda76));
            g.fillPolygon(new int[]{66,80,94,94,66},new int[]{78,50,78,152,152},5);
            g.setColor(new Color(0xfff1ca));
            g.fillRect(70,78,10,74);
        } else {
            for (int i=0;i<52;i++) {
                int x=rng.nextInt(240)-40, y=rng.nextInt(350)-45;
                g.setColor(i%2==0 ? new Color(0,0,0,90) : new Color(accent.getRed(),accent.getGreen(),accent.getBlue(),rng.nextInt(170)));
                g.fillPolygon(new int[]{x,x+94,x+36},new int[]{y,y-113,y-27},3);
            }
            if (violet) {
                g.setStroke(new BasicStroke(9));
                g.setColor(new Color(0xc5a8ff));
                g.draw(new Arc2D.Double(28,68,104,104,28,285,Arc2D.OPEN));
                g.setColor(new Color(0x0d0435));
                g.fillOval(44,84,72,72);
            } else if (red) {
                for (int y=0;y<256;y+=8) for (int x=0;x<160;x+=8) {
                    int r=126+rng.nextInt(48)+(int)(65*Math.sin(y*Math.PI/256));
                    g.setColor(new Color(r,12,29));
                    g.fillRect(x,y,8,8);
                }
                g.setColor(Color.WHITE);
                g.fillPolygon(new int[]{14,80,146,86,86,110,80,50,74,74},
                        new int[]{181,63,181,153,134,145,101,145,134,153},10);
            } else {
                g.setColor(new Color(0x101940));
                g.fillRect(0,0,160,256);
                g.setColor(new Color(0xe3f2ff));
                for (int i=0;i<55;i++) g.fillRect(rng.nextInt(160),rng.nextInt(210),3,3);
                g.fillOval(40,70,81,81);
                g.setColor(new Color(0x101940));
                g.fillOval(61,58,75,75);
                for (int i=0;i<3;i++) {
                    g.setColor(new Color(52-i*12,62-i*13,134-i*22));
                    for (int x=0;x<160;x+=5) {
                        int y=197+18*i+(int)(14*Math.sin(i*2+x*.058));
                        g.fillRect(x,y,5,256-y);
                    }
                }
            }
        }
        g.dispose();
        if (pixel) {
            BufferedImage small = new BufferedImage(20,32,BufferedImage.TYPE_INT_ARGB);
            g = small.createGraphics();
            g.drawImage(face,0,0,20,32,null);
            g.dispose();
            face = small;
        }
        BufferedImage atlas = new BufferedImage(1024,512,BufferedImage.TYPE_INT_ARGB);
        g = atlas.createGraphics();
        g.setColor(new Color(0x071827));
        g.fillRect(0,0,352,272);
        g.drawImage(face,16,16,160,256,null);
        g.drawImage(face,192,16,160,256,null);
        g.dispose();
        return atlas;
    }
}
