package dev.aether.fabric.ui;

import java.io.File;
import java.io.IOException;
import java.util.Arrays;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import static dev.aether.fabric.ui.MenuArt.Style;

final class AppearanceScreen extends GuiScreen implements WorldCover {
    @Override public boolean coversWorld() { return true; }

    private final GuiScreen parent;
    private final MenuArt art = new MenuArt();
    private String notice = "Left / right click to adjust  ·  Copy a colour or file path, then click its control to paste";
    private final String[] fonts = {"Default","Dialog","Serif","Monospaced","SansSerif"};
    private int factor, left, top;
    private int texture, cachedWidth, cachedRevision=-1;
    private String cachedNotice;
    private static final int[] ORDER={0,1,2,3,4,5,9, 6,7,8,10,11,12,13, 14,15,16,17,18,19,20};

    private void releaseTexture() {
        if(texture!=0) net.minecraft.client.renderer.texture.TextureUtil.deleteTexture(texture);
        texture=0;
    }
    private float scale;
    AppearanceScreen(GuiScreen parent) { this.parent=parent; }
    private int px(int n) { return Math.round(n*scale); }

    @Override public void drawScreen(int mx,int my,float dt) {
        Appearance a=Appearance.current;
        AetherTheme t=AetherTheme.current();
        factor=new ScaledResolution(mc).getScaleFactor();
        scale=Math.min(mc.displayWidth/730f,mc.displayHeight/440f);
        left=(mc.displayWidth-px(680))/2;
        top=(mc.displayHeight-px(398))/2;
        int hover=hit(mx,my);
        drawRect(0,0,width,height,0xff090b10);
        GlStateManager.pushMatrix();
        GlStateManager.scale(1f/factor,1f/factor,1);
        GlStateManager.enableBlend();
        GlStateManager.color(1,1,1,1);
        if(texture==0 || cachedWidth!=px(680) || cachedRevision!=Appearance.revision || !notice.equals(cachedNotice)) {
            releaseTexture();
            cachedWidth=px(680);
            cachedRevision=Appearance.revision;
            cachedNotice=notice;
            texture=MenuArt.upload(render(a,t));
        }
        MenuArt.blit(texture,left,top,px(680),px(398));
        if(hover>=0) art.draw(Style.HIGHLIGHT,"",false,left+px(18+hover/7*217),top+px(64+hover%7*37),px(208),px(32),scale);
        GlStateManager.popMatrix();
        GlStateManager.disableBlend();
    }

    private java.awt.image.BufferedImage render(Appearance a,AetherTheme t) {
        java.awt.image.BufferedImage canvas=new java.awt.image.BufferedImage(px(680),px(398),java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g=canvas.createGraphics();
        g.scale(scale,scale);
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(java.awt.RenderingHints.KEY_TEXT_ANTIALIASING,java.awt.RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        StudioArt.fillRound(g,0,0,679,397,12,t.bg);
        StudioArt.drawRound(g,0,0,679,397,12,t.border,1);
        g.setFont(StudioArt.F_HEADING);
        g.setColor(new java.awt.Color(t.text,true));
        g.drawString("Appearance",19,29);
        g.setFont(StudioArt.F_SMALL);
        String[] headings={"COLOUR  /  SHAPE","TYPE  /  BACKDROP","MENU  /  THEME FILE"};
        g.setColor(new java.awt.Color(t.modsAccent,true));
        for(int i=0;i<3;i++) g.drawString(headings[i],20+i*217,54);
        int[] swatches={t.bg,t.sidebar,t.card,t.cardHover,t.textSec,t.modsAccent};
        for(int i=0;i<swatches.length;i++) {
            StudioArt.fillRound(g,525+i*23,14,18,16,4,swatches[i]);
            StudioArt.drawRound(g,525+i*23,14,18,16,4,t.border,1);
        }
        String[] labels={"Palette   /   "+t.label,"Accent   /   "+(a.accent.isEmpty()?"Preset":"#"+a.accent),
            "Surface   /   "+(a.surface.isEmpty()?"Preset":"#"+a.surface),"Opacity   /   "+a.opacity+"%",
            "Corners   /   "+a.radius+" px","Shadow   /   "+a.shadow+"%  ·  "+a.spread+"  ·  "+a.softness,"Font   /   "+a.family,
            "Type size   /   "+a.size+"%","Weight   /   "+(a.bold?"Bold":"Regular"),
            "Spacing   /   "+new String[]{"Compact","Normal","Spacious"}[a.density],
            "Backdrop   /   "+(a.background.isEmpty()?"Default":new File(a.background).getName()),
            "Backdrop blur   /   "+a.blur,"Blur passes   /   "+a.quality,
            "Transition   /   "+(a.duration==0?"Off":a.duration+" ms"),"Easing   /   "+(a.ease?"Ease out":"Linear"),
            "Clock   /   "+(a.clock?"On":"Off"),"Minimal menu   /   "+(a.minimal?"On":"Off"),
            "Reset appearance","Import theme.properties","Export theme.properties","Save & return"};
        for(int i=0;i<labels.length;i++){
            int id=ORDER[i],x=18+i/7*217,y=64+i%7*37;
            StudioArt.fillRound(g,x,y,208,32,6,id==20?t.modsAccent:t.card);
            String[] parts=labels[id].split("   /   ",2);
            g.setFont(StudioArt.F_SMALL);
            g.setColor(new java.awt.Color(id==20?0xff10131a:id==17?t.error:t.text,true));
            g.drawString(parts[0],x+10,y+20);
            if(parts.length>1) {
                String value=StudioArt.ellipsize(g.getFontMetrics(),parts[1],98);
                int tx=x+197-g.getFontMetrics().stringWidth(value);
                if(id==1 || id==2) StudioArt.fillRound(g,tx-16,y+11,10,10,3,id==1?t.modsAccent:t.bg);
                g.setColor(new java.awt.Color(t.textSec,true));
                g.drawString(value,tx,y+20);
            } else g.drawString("›",x+186,y+20);
        }
        for(int n=a.softness;n>=0;n--) {
            int r=a.spread+n;
            StudioArt.fillRound(g,18-r,333-r,642+2*r,34+2*r,7+r,(a.shadow*255/100/(a.softness+1))<<24);
        }
        StudioArt.fillRound(g,18,331,642,34,7,t.sidebar);
        StudioArt.fillRound(g,28,341,14,14,4,t.modsAccent);
        g.setColor(new java.awt.Color(t.text,true));
        g.setFont(StudioArt.F_BODY);
        g.drawString("Aether Studio    /    "+t.label+"    ·    Aa Bb  012345",51,352);
        g.setColor(new java.awt.Color(t.textMuted,true));
        g.setFont(StudioArt.F_TINY);
        g.drawString(StudioArt.ellipsize(g.getFontMetrics(),notice,638),20,384);
        g.dispose();
        return canvas;
    }

    private int hit(int mx,int my) {
        if(scale<=0) return -1;
        int x=(int)((mx*factor-left)/scale)-18,y=(int)((my*factor-top)/scale)-64;
        return x<0||y<0||x>=651||y>=259||x%217>=208||y%37>=32 ? -1 : x/217*7+y/37;
    }

    @Override protected void mouseClicked(int x,int y,int button) {
        Appearance a=Appearance.current;
        int d=button==1?-1:1;
        try {
            int slot=hit(x,y);
            if(slot<0) return;
            switch(ORDER[slot]) {
                case 0:a.palette=AetherTheme.cycle(d).label; break;
                case 1:a.accent=d<0?"":Appearance.color(getClipboardString()); break;
                case 2:a.surface=d<0?"":Appearance.color(getClipboardString()); break;
                case 3:a.opacity=Math.max(40,Math.min(100,a.opacity+d*4)); break;
                case 4:a.radius=Math.floorMod(a.radius+d,17); break;
                case 5:
                    if(isShiftKeyDown()) a.spread=Math.floorMod(a.spread+d,7);
                    else if(isCtrlKeyDown()) a.softness=Math.floorMod(a.softness+d,9);
                    else a.shadow=Math.floorMod(a.shadow/10+d,9)*10;
                    notice="Shadow   /   Click for opacity, Shift + click for spread, Ctrl + click for softness";
                    break;
                case 6:a.family=fonts[Math.floorMod(Arrays.asList(fonts).indexOf(a.family)+d,fonts.length)];break;
                case 7:a.size=85+5*Math.floorMod((a.size-85)/5+d,6);break;
                case 8:a.bold=!a.bold;break;
                case 9:a.density=Math.floorMod(a.density+d,3);break;
                case 10:
                    String path=getClipboardString().trim().replace("\"","");
                    if(d>0 && (!new File(path).isAbsolute() || !new File(path).isFile())) {notice="Copy an absolute local file path first. Right click restores the default.";return;}
                    a.background=d<0?"":path;break;
                case 11:a.blur=Math.floorMod(a.blur+2*d,22);break;
                case 12:a.quality=1+Math.floorMod(a.quality-1+d,3);break;
                case 13:a.duration=Math.floorMod(a.duration+20*d,320);break;
                case 14:a.ease=!a.ease;break;
                case 15:a.clock=!a.clock;break;
                case 16:a.minimal=!a.minimal;break;
                case 17:a=new Appearance(); a.palette="Graphite";break;
                case 18:a=Appearance.read(Appearance.root.resolve("theme.properties"),false);notice="Imported from aether/theme.properties";break;
                case 19:a.save(false);notice="Saved to aether/theme.properties";return;
                case 20:a.save(true);mc.displayGuiScreen(parent);return;
                default:return;
            }
            Appearance.apply(a);
            art.clear();
        } catch(IllegalArgumentException e){notice="Copy #RRGGBB, rgb 32,64,128 or hsv 210,75,80. Right click clears a colour.";}
          catch(IOException e){notice="Could not read or write the theme in the aether folder.";}
    }
    @Override protected void keyTyped(char c,int key) { if(key==Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent); }
    @Override public void onGuiClosed() {
        art.clear();
        releaseTexture();
        try { Appearance.current.save(true); } catch(IOException ignored) {}
    }
}
