package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.fabric.graphics.VideoProfile;
import dev.aether.fabric.graphics.VideoProfile.Preset;
import dev.aether.module.AbstractModule;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import static dev.aether.fabric.ui.MenuArt.Style;

/** First-run choices are staged until Finish. The same flow can be reopened from Video Settings. */
public final class VideoSetup extends GuiScreen {
    private static final String[] IDS={"block_overlay","custom_crosshair","hud_keystrokes","hud_cps","hud_fps","hud_ping","hud_coordinates","hud_armor"};
    private static final String[] LABELS={"Block Overlay","Custom Crosshair","Keystrokes","CPS Counter","FPS Counter","Ping","Coordinates","Armor Status"};
    private static final String[] DESCRIPTIONS={"75% world scale   /   Fast trees   /   No clouds",
        "Native resolution   /   Smart trees   /   No clouds",
        "Native resolution   /   Soft lighting   /   Flat clouds",
        "Native resolution   /   Fancy clouds   /   Dynamic lights"};
    private final GuiScreen parent;
    private final boolean first;
    private final boolean[] choices=new boolean[IDS.length];
    private final MenuArt art=new MenuArt();
    private final List<Hit> hits=new ArrayList<>();
    private int step, factor, backdrop, bw, bh, plainBlock, markedBlock;
    private final java.util.ArrayDeque<Long> clicks=new java.util.ArrayDeque<>();
    private int mx,my;
    private float k;
    private int x0,y0;
    private Preset preset;
    private static final class Hit {
        final int x,y,w,h,action;
        Hit(int x,int y,int w,int h,int action) {
            this.x=x;this.y=y;this.w=w;this.h=h;this.action=action;
        }
        boolean contains(int px,int py) {return px>=x && py>=y && px<x+w && py<y+h;}
    }
    public VideoSetup(GuiScreen parent,boolean first) {
        this.parent=parent;
        this.first=first;
        for (int i=0;i<IDS.length;i++) {
            AbstractModule mod=AbstractModule.getModule(IDS[i]);
            choices[i]=mod!=null && mod.isEnabled();
        }
    }
    @Override public void initGui() {
        factor=new ScaledResolution(mc).getScaleFactor();
        k=Math.min(mc.displayWidth/860f,mc.displayHeight/484f);
        x0=(mc.displayWidth-px(860))/2;
        y0=(mc.displayHeight-px(484))/2;
        if (backdrop==0) {
            BufferedImage img=AetherMainMenuScreen.resourceImage("mountain-night.png");
            backdrop=MenuArt.upload(img); bw=img.getWidth(); bh=img.getHeight();
            plainBlock=block(false); markedBlock=block(true);
        }
    }
    // Paint the preview once per screen, including the player's existing outline and fill.
    private int block(boolean marked) {
        BufferedImage image=new BufferedImage(192,192,BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g=image.createGraphics();
        g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
        java.util.Random rng=new java.util.Random(18);
        int[][] faces={{96,9,5,2,-5,2},{16,41,5,2,0,7},{96,73,5,-2,0,7}};
        for (int i=0;i<faces.length;i++) {
            int[] face=faces[i];
            java.awt.geom.AffineTransform tx=g.getTransform();
            g.transform(new java.awt.geom.AffineTransform(face[2],face[3],face[4],face[5],face[0],face[1]));
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_OFF);
            for (int x=0;x<16;x++) for (int y=0;y<16;y++) {
                boolean grass=i==0 || y<3+rng.nextInt(3);
                int base=grass ? 0x72ad47 : 0x926340;
                int amount=rng.nextInt(28)-(i==2 ? 40 : i==1 ? 23 : 10);
                g.setColor(new java.awt.Color(base+amount*0x010101));
                g.fillRect(x,y,1,1);
            }
            g.setTransform(tx);
        }
        if (marked) {
            AbstractModule mod=AbstractModule.getModule(IDS[0]);
            java.awt.Polygon hull=new java.awt.Polygon(new int[]{96,176,176,96,16,16},new int[]{9,41,153,185,153,41},6);
            if (mod.boolValue("fill",false)) {
                g.setColor(new java.awt.Color(mod.intValue("fillColor",0x4452beeb),true));g.fill(hull);
            }
            if (mod.boolValue("outline",true)) {
                g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new java.awt.Color(mod.intValue("outlineColor",0x8852beeb),true));
                g.setStroke(new java.awt.BasicStroke(2*mod.intValue("thickness",2)));
                g.draw(hull);g.drawLine(16,41,96,73);g.drawLine(96,73,176,41);g.drawLine(96,73,96,185);
            }
        }
        g.dispose();
        return MenuArt.upload(image);
    }
    private void key(String name,int code,int x,int y) {
        box(Keyboard.isKeyDown(code)?Style.HIGHLIGHT:Style.INPUT,name,x,y,22,20,-1);
    }

    private int px(int n) {return Math.round(k*n);}
    private void box(Style style,String label,int x,int y,int w,int h,int action) {
        Hit hit=new Hit(x0+px(x),y0+px(y),px(w),px(h),action);
        if (action>=0) hits.add(hit);
        art.draw(style,label,action>=0 && hit.contains(mx,my),hit.x,hit.y,hit.w,hit.h,k);
    }
    private void text(String label,int x,int y,int w) {box(Style.TEXT,label,x,y,w,20,-1);}
    @Override public void drawScreen(int mouseX,int mouseY,float partial) {
        hits.clear();
        mx=mouseX*factor;my=mouseY*factor;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.scale(1f/factor,1f/factor,1f);
            GlStateManager.enableTexture2D(); GlStateManager.enableBlend();
            GlStateManager.blendFunc(770,771); GlStateManager.disableAlpha(); GlStateManager.color(1,1,1,1);
            float zoom=Math.max(mc.displayWidth/(float)bw,mc.displayHeight/(float)bh);
            int w=Math.round(bw*zoom),h=Math.round(bh*zoom);
            MenuArt.blit(backdrop,(mc.displayWidth-w)/2,(mc.displayHeight-h)/2,w,h);
            box(Style.PANEL,"",161,58,538,368,-1);
            box(Style.HEADING,"A E T H E R     /     0"+(step+1)+"   OF   03",196,76,468,18,-1);
            box(Style.TITLE,step==0?"How do you want to play?":step==1?"Choose your combat tools":"What should your HUD show?",205,101,450,32,-1);
            if (step==0) {
                for (int i=0;i<4;i++) {
                    Preset p=Preset.values()[i];
                    int y=151+i*49;
                    box(Style.INPUT,"",193,y,474,41,10+i);
                    if (p==preset || hits.get(hits.size()-1).contains(mx,my)) box(Style.HIGHLIGHT,"",193,y,474,41,-1);
                    box(Style.HEADING,p.title,198,y+10,128,21,-1);
                    text(DESCRIPTIONS[i],325,y+10,336);
                }
                box(Style.MUTED,"Keep current settings to choose modules only.",202,344,456,19,-1);
            } else {
                for(int i=0;i<4;i++) {
                    int index=i+(step-1)*4;
                    box(Style.INPUT,"",194,158+i*48,196,39,-1);
                    box(choices[index]?Style.ON:Style.OFF,LABELS[index],194,158+i*48,196,39,20+index);
                }
                box(Style.INPUT,"",403,158,263,183,-1);
                box(Style.HEADING,"PREVIEW",412,169,245,18,-1);
                if (step==1) {
                    MenuArt.blit(choices[0]?markedBlock:plainBlock,x0+px(499),y0+px(188),px(70),px(70));
                    if (choices[1]) {
                        int cx=x0+px(534),cy=y0+px(223);
                        int color=AbstractModule.getModule(IDS[1]).intValue("color",0xffffffff);
                        for (int sign : new int[]{-1,1}) {
                            drawRect(cx+sign*px(2),cy-1,cx+sign*px(7),cy+1,color);
                            drawRect(cx-1,cy+sign*px(2),cx+1,cy+sign*px(7),color);
                        }
                        GlStateManager.enableBlend();
                        GlStateManager.color(1,1,1,1);
                    } else text("+",524,213,20);
                    if (choices[2]) {
                        key("W",Keyboard.KEY_W,523,262); key("A",Keyboard.KEY_A,498,284);
                        key("S",Keyboard.KEY_S,523,284); key("D",Keyboard.KEY_D,548,284);
                    }
                    while (!clicks.isEmpty() && System.nanoTime()-clicks.peekFirst()>1000000000L) clicks.removeFirst();
                    if (choices[3]) text(clicks.size()+" CPS",455,310,158);
                } else {
                    if (choices[4]) text("164 FPS",417,197,104);
                    if (choices[5]) text("32 ms",547,197,104);
                    if (choices[6]) text("X  64       Y  91       Z  410",420,249,229);
                    if (choices[7]) text("Armor     100%    96%    98%    92%",411,305,247);
                }
                box(Style.MUTED,step==1?"Try WASD or click in the preview to test your tools.":"You can change these modules later with Right Shift.",193,345,474,20,-1);
            }
            box(Style.MAIN,step==0?(first?"Skip setup":"Cancel"):"Back",194,375,122,30,0);
            box(Style.MAIN,step==2?"Finish":step==0 && preset==null?"Keep current":"Next",523,375,143,30,1);
        } finally {
            GlStateManager.enableAlpha(); GlStateManager.disableBlend(); GlStateManager.popMatrix();
        }
    }
    @Override protected void mouseClicked(int x,int y,int button) {
        if (button!=0) return;
        if (step==1 && choices[3] && x*factor>x0+px(403) && x*factor<x0+px(666)
                && y*factor>y0+px(158) && y*factor<y0+px(341)) clicks.addLast(System.nanoTime());
        for (Hit hit:hits) if (hit.contains(x*factor,y*factor)) { choose(hit.action); return; }
    }
    private void choose(int action) {
        if (action>=20) {int i=action-20;choices[i]=!choices[i];}
        else if (action>=10) preset=Preset.values()[action-10];
        else if (action==0 && step>0) step--;
        else if (action==1 && step<2) step++;
        else {
            if (action==1) {
                if (preset!=null) preset.apply(mc);
                for(int i=0;i<IDS.length;i++) VideoProfile.enable(IDS[i],choices[i]);
                FabricModuleConfig.changed(); FabricModuleConfig.flush();
            }
            if (first) {VideoProfile.configured=true;VideoProfile.save();}
            mc.displayGuiScreen(parent);
        }
    }
    @Override protected void keyTyped(char c,int code) {
        if (code==Keyboard.KEY_ESCAPE) choose(0);
        if (code==Keyboard.KEY_RETURN) choose(1);
    }
    @Override public void onGuiClosed() {
        art.clear(); TextureUtil.deleteTexture(plainBlock); TextureUtil.deleteTexture(markedBlock);
        TextureUtil.deleteTexture(backdrop); backdrop=0;
    }
}
