package dev.aether.fabric.ui;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;

/** Java2D only. No Minecraft, LWJGL, texture manager or live module access during pre-launch. */
final class StartupArt {
    static final int WIDTH = 640, HEIGHT = 360;
    private static final int LOGO = 112;
    private final Color base, accent, secondary, text;
    private final Font title, caption;
    private final Appearance.Intro mode;
    private final boolean details;
    private final BufferedImage backdrop = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
    private final BufferedImage sweep;
    private final int logoHeight;

    StartupArt(Appearance settings) {
        Appearance colors = settings.copy();
        if (!settings.startupPalette.isEmpty()) {
            colors.palette = settings.startupPalette;
            colors.accent = colors.surface = "";
        }
        AetherTheme t = AetherTheme.fromLabel(colors.palette);
        base = new Color(t.background(colors));
        accent = new Color(t.highlight(colors));
        secondary = colors.accent.isEmpty() ? new Color(t.defaultSecondary()) : accent.darker();
        text = new Color(BrandImage.ink(base.getRGB()));
        mode = settings.intro;
        details = settings.startupDetails;
        title = settings.font(Assets.FONT.deriveFont(22f));
        caption = settings.font(Assets.FONT.deriveFont(12f));
        logoHeight = Assets.LOGO_IMAGE.getHeight()/2;
        sweep = new BufferedImage(LOGO*2,logoHeight*2,BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = backdrop.createGraphics();
        try {
            g.setColor(base);
            g.fillRect(0,0,WIDTH,HEIGHT);
            g.setPaint(new RadialGradientPaint(320,143,310,new float[]{0,1},new Color[]{
                new Color((accent.getRGB() & 0xffffff) | 0x21000000,true),new Color(0,true)}));
            g.fillRect(0,0,WIDTH,HEIGHT);
        } finally { g.dispose(); }
    }

    private static final class Assets {
        static final BufferedImage LOGO_IMAGE = logo();
        static final Font FONT = font();
        private static Font font() {
            try (InputStream stream = StartupArt.class.getResourceAsStream("/assets/aether/fonts/Inter-SemiBold.ttf")) {
                if (stream != null) return Font.createFont(Font.TRUETYPE_FONT,stream);
            } catch (IOException | FontFormatException ignored) {}
            return new Font("SansSerif",Font.BOLD,12);
        }
        private static BufferedImage logo() {
            try (InputStream stream = StartupArt.class.getResourceAsStream("/assets/aether/menu/aether-emblem.png")) {
                if (stream == null) throw new IOException("Missing Aether emblem");
                BufferedImage source = ImageIO.read(stream);
                BufferedImage cropped = BrandImage.crop(source);
                return BrandImage.reduce(cropped,LOGO*2,Math.max(2,Math.round(
                        LOGO*2f*cropped.getHeight()/cropped.getWidth())));
            } catch (IOException error) { throw new IllegalStateException(error); }
        }
    }

    static double ease(double t) {
        double x = Math.max(0,Math.min(1,t));
        return x*x*(3-2*x);
    }

    void paint(Graphics2D dest, double seconds, double progress, String status) {
        Graphics2D g = (Graphics2D)dest.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(backdrop,0,0,null);
            double time = mode == Appearance.Intro.STATIC ? 2 : seconds;
            int y=140-logoHeight/2;
            if(mode==Appearance.Intro.ASSEMBLE && time<.84) {
                for(int i=0;i<3;i++) {
                    double f=ease((time-.1*i)/.63);
                    int l=i*LOGO/3, r=(i+1)*LOGO/3;
                    int x=264+(int)Math.round((i-1)*54*(1-f));
                    int top=y+(int)Math.round((i==1?40:-23)*(1-f));
                    g.setComposite(AlphaComposite.SrcOver.derive((float)f));
                    g.drawImage(Assets.LOGO_IMAGE,x+l,top,x+r,top+logoHeight,l*2,0,r*2,logoHeight*2,null);
                }
            } else {
                g.setComposite(AlphaComposite.SrcOver.derive((float)ease(time/.65)));
                g.drawImage(Assets.LOGO_IMAGE,264,y,LOGO,logoHeight,null);
            }
            if(time>.82 && time<1.65) {
                Graphics2D mask=sweep.createGraphics();
                try {
                    mask.setComposite(AlphaComposite.Src);
                    mask.drawImage(Assets.LOGO_IMAGE,0,0,null);
                    mask.setComposite(AlphaComposite.SrcIn);
                    int x=(int)((time-.82)*532)-80;
                    mask.setPaint(new LinearGradientPaint(x-55,0,x+55,40,new float[]{0,.5f,1},
                        new Color[]{new Color(0,true),accent,new Color(0,true)}));
                    mask.fillRect(0,0,sweep.getWidth(),sweep.getHeight());
                } finally { mask.dispose(); }
                g.drawImage(sweep,264,y,LOGO,logoHeight,null);
            }
            double f=ease((time-.57)/.55);
            g.setComposite(AlphaComposite.SrcOver.derive((float)f));
            label(g,"A  E  T  H  E  R",226+(int)(9*(1-f)),title);
            g.setComposite(AlphaComposite.SrcOver.derive(.17f));
            g.fillRoundRect(135,292,370,3,3,3);
            g.setComposite(AlphaComposite.SrcOver);
            g.setPaint(new GradientPaint(135,0,secondary,498,0,accent));
            g.fillRoundRect(135,292,(int)Math.round(370*progress),3,3,3);
            if(details) {
                g.setComposite(AlphaComposite.SrcOver.derive(.8f));
                label(g,status,319,caption);
            }
        } finally { g.dispose(); }
    }

    private void label(Graphics2D g,String s,int y,Font font) {
        g.setColor(text);
        g.setFont(font);
        g.drawString(s,(WIDTH-g.getFontMetrics().stringWidth(s))/2,y);
    }
}
