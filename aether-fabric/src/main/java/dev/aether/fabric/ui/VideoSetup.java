package dev.aether.fabric.ui;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.fabric.graphics.VideoProfile;
import dev.aether.fabric.graphics.VideoProfile.Preset;
import dev.aether.module.AbstractModule;
import dev.aether.module.setting.Setting;
import dev.aether.module.impl.hud.HudGlobalStyle;
import dev.aether.module.impl.hud.HudTextModule;
import dev.aether.fabric.font.AetherFontManager;
import org.lwjgl.input.Mouse;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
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
    private final SetupDraft[] drafts=new SetupDraft[IDS.length];
    private final int[] selected={0,4};
    private int page, editingColor=-1;
    private final java.util.ArrayDeque<Long> rightClicks=new java.util.ArrayDeque<>();
    private final MenuArt art=new MenuArt();
    private final List<Hit> hits=new ArrayList<>();
    private int step, factor, backdrop, bw, bh, blockTexture;
    private final java.util.ArrayDeque<Long> clicks=new java.util.ArrayDeque<>();
    private int mx,my;
    private float k;
    private int x0,y0;
    private Preset preset;
    private ItemStack[] armor;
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
            if (mod!=null) drafts[i]=new SetupDraft(mod.settings(),mod.isEnabled());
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
        }
    }
    // Rebuild only after a visual edit.
    private int block(SetupDraft d) {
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
        java.awt.Polygon hull=new java.awt.Polygon(new int[]{96,176,176,96,16,16},new int[]{9,41,153,185,153,41},6);
        if (d.flag("fill")) {
            g.setColor(new java.awt.Color(d.number("fillColor"),true));g.fill(hull);
        }
        if (d.flag("outline")) {
            g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING,java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new java.awt.Color(d.number("color"),true));
            g.setStroke(new java.awt.BasicStroke(2*d.number("thickness")));
            g.draw(hull);g.drawLine(16,41,96,73);g.drawLine(96,73,176,41);g.drawLine(96,73,96,185);
        }
        g.dispose();
        return MenuArt.upload(image);
    }
    private static final int PAGE = 6;
    private static final int[] SWATCHES = {
        0xffffff, 0xa6b5cb, 0x12141a, 0xff566a, 0xff993e, 0xffdf56,
        0x77e592, 0x31d5cc, 0x52beeb, 0x5282ff, 0xb784ff, 0xff7dcb
    };

    private void modules() {
        int start = (step - 1) * 4;
        int index = selected[step - 1];
        SetupDraft d = drafts[index];
        box(Style.HEADING,"MODULES",94,134,154,20,-1);
        for (int i=start;i<start+4;i++) {
            int y=160+(i-start)*47;
            box(Style.INPUT,"",94,y,154,39,-1);
            if (i==index) box(Style.HIGHLIGHT,"",94,y,154,39,-1);
            if (drafts[i]==null) box(Style.MUTED,LABELS[i]+" (unavailable)",94,y,154,39,-1);
            else box(drafts[i].enabled?Style.ON:Style.OFF,LABELS[i],94,y,154,39,20+i);
        }
        box(Style.HEADING,LABELS[index]+"   /   PREVIEW",260,134,252,20,-1);
        box(Style.INPUT,"",260,160,252,180,-1);
        if (d==null) {
            text("Select an available module",260,240,252);
            return;
        }
        preview(index,d);
        String hint = index==2 ? "Try WASD, Space and mouse buttons" :
            index==3 ? "Click here to test left and right CPS" :
            index==0 ? "Outline and fill on a sample block" :
            index==1 ? "First-person view" : "Sample HUD data";
        box(Style.MUTED,d.enabled?hint:"Preview only   /   Module off",260,344,252,20,-1);
        if (editingColor >= 0) colorEditor(d);
        else settings(d);
        box(Style.MUTED,"Click a name to enable or inspect. Use its switch to turn it off.",229,381,402,21,-1);
    }

    private void settings(SetupDraft d) {
        box(Style.HEADING,"SETTINGS",524,134,128,20,-1);
        box(Style.ROW,"Revert",698,134,68,20,4);
        for (int i=page*PAGE; i<Math.min(d.size(),(page+1)*PAGE); i++) {
            Setting<?> s=d.control(i);
            int y=160+(i%PAGE)*31;
            int action=100+i*2;
            box(Style.INPUT,"",524,y,242,26,-1);
            if (s.type()==Setting.SettingType.BOOLEAN) {
                box(d.flag(s.id())?Style.ON:Style.OFF,s.label(),524,y,242,26,action);
            } else {
                text(s.label(),526,y+3,121);
                if (s.type()==Setting.SettingType.COLOR) {
                    int argb=d.number(s.id());
                    swatch(654,y+6,14,argb);
                    box(Style.ROW,d.hex(s.id()),648,y,118,26,action);
                } else {
                    box(Style.ROW,"−",648,y,27,26,action);
                    text(d.text(s.id()),675,y+3,64);
                    box(Style.ROW,"+",739,y,27,26,action+1);
                }
            }
        }
        if (d.size()>PAGE) {
            if (page>0) box(Style.ROW,"Previous",524,347,80,20,2);
            text((page+1)+" / "+((d.size()+PAGE-1)/PAGE),606,347,78);
            if ((page+1)*PAGE<d.size()) box(Style.ROW,"More  >",686,347,80,20,3);
        } else if (d.flag("inheritStyle") && HudGlobalStyle.active()!=null) {
            box(Style.MUTED,"Local color or background overrides global style.",524,347,242,20,-1);
        }
    }

    private void colorEditor(SetupDraft d) {
        Setting<?> setting=d.control(editingColor);
        int argb=d.number(setting.id());
        box(Style.HEADING,setting.label(),524,134,242,20,-1);
        for (int i=0;i<SWATCHES.length;i++) {
            int x=532+i%6*38, y=162+i/6*38;
            box((argb&0xffffff)==SWATCHES[i]?Style.HIGHLIGHT:Style.INPUT,"",x,y,33,33,40+i);
            swatch(x+6,y+6,21,SWATCHES[i]);
        }
        box(Style.INPUT,"",524,248,242,30,-1);
        box(Style.ROW,"−",524,248,36,30,6);
        text("Opacity   "+Math.round((argb>>>24)*100f/255)+"%",560,253,170);
        box(Style.ROW,"+",730,248,36,30,7);
        box(Style.MAIN,"Done",583,299,124,30,5);
    }

    private void swatch(int x,int y,int size,int color) {
        drawRect(x0+px(x),y0+px(y),x0+px(x+size),y0+px(y+size),color|0xff000000);
        restoreMenu();
    }

    private static void restoreMenu() {
        GlStateManager.enableTexture2D();
        GlStateManager.enableBlend();
        GlStateManager.blendFunc(770,771);
        GlStateManager.disableAlpha();
        GlStateManager.color(1,1,1,1);
    }

    private void preview(int index,SetupDraft d) {
        int cx=x0+px(386),cy=y0+px(250);
        if (index==0) {
            if (blockTexture==0) blockTexture=block(d);
            MenuArt.blit(blockTexture,x0+px(313),y0+px(177),px(146),px(146));
            return;
        }
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(cx,cy,0f);
            if (index==1) {
                GlStateManager.scale(k*1.4f,k*1.4f,1);
                AetherHud.drawCrosshairAt(d.number("offsetX"),d.number("offsetY"),d.number("size"),
                    d.number("gap"),d.number("thickness"),d.number("color"),d.flag("outline"),
                    d.number("outlineColor"),d.number("dotSize"),d.text("shape"),d.flag("showDot"));
                return;
            }
            HudGlobalStyle global=d.flag("inheritStyle")?HudGlobalStyle.active():null;
            int color=global==null?d.number("color"):global.intValue("textColor",0xffffffff);
            boolean bg=global==null?d.flag("background"):global.boolValue("background",true);
            float scale=d.number("scalePercent")/100f;
            int left=cps(clicks), right=cps(rightClicks);
            if (index==2) {
                float zoom=k*scale*.9f;
                GlStateManager.scale(zoom,zoom,1);
                GlStateManager.translate(-37,d.flag("mouseButtons")?-46:-35,0);
                int idle=d.flag("background")?0xaa061d35:0x66061d35;
                key("W",Keyboard.KEY_W,25,0,24,24,color,idle);
                key("A",Keyboard.KEY_A,0,25,24,24,color,idle);
                key("S",Keyboard.KEY_S,25,25,24,24,color,idle);
                key("D",Keyboard.KEY_D,50,25,24,24,color,idle);
                key("SPACE",Keyboard.KEY_SPACE,0,50,74,20,color,idle);
                if (d.flag("mouseButtons")) {
                    key(d.flag("showCps")?"L "+left:"LMB",-1,0,72,36,20,color,idle);
                    key(d.flag("showCps")?"R "+right:"RMB",-2,38,72,36,20,color,idle);
                }
                return;
            }
            if (index==7) {
                if (armor==null) {
                    armor=new ItemStack[]{new ItemStack(Items.diamond_helmet),new ItemStack(Items.diamond_chestplate),
                        new ItemStack(Items.diamond_leggings),new ItemStack(Items.diamond_boots)};
                    for (int i=0;i<armor.length;i++) armor[i].setItemDamage(i*34);
                }
                GlStateManager.scale(k*scale,k*scale,1);
                GlStateManager.translate(-34,-37,0);
                if (bg) drawRect(0,0,68,74,global==null?0xaa061d35:global.intValue("backgroundColor",0xaa101216));
                GlStateManager.enableAlpha();
                boolean depth=org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_DEPTH_TEST);
                try {
                    AetherHud.drawArmorRows(mc,mc.fontRendererObj,armor,armor.length,color);
                } finally {
                    if (depth) GlStateManager.enableDepth();
                    else GlStateManager.disableDepth();
                }
                return;
            }
            String sample=index==3?"CPS  "+left+" L  /  "+right+" R":
                ((HudTextModule)AbstractModule.getModule(IDS[index])).sampleText();
            String family=global==null?"Minecraft":global.stringValue("fontFamily","Minecraft");
            int size=global==null?18:global.intValue("fontSize",18);
            int width=AetherFontManager.stringWidth(mc,family,size,sample)+6;
            float zoom=k*Math.min(1.6f*scale,230f/width);
            GlStateManager.scale(zoom,zoom,1);
            GlStateManager.translate(-width/2f,-6f,0);
            if (bg) drawRect(0,0,width,12,global==null?0xaa061d35:global.intValue("backgroundColor",0xaa101216));
            if (global!=null && global.boolValue("border",false)) {
                int edge=global.intValue("borderColor",0xff6495ed);
                drawRect(0,0,width,1,edge); drawRect(0,11,width,12,edge);
                drawRect(0,0,1,12,edge); drawRect(width-1,0,width,12,edge);
            }
            AetherFontManager.drawString(mc,family,size,sample,3,2,color,global==null||global.boolValue("textShadow",true));
        } finally {
            GlStateManager.popMatrix();
            restoreMenu();
        }
    }

    private static int cps(java.util.ArrayDeque<Long> queue) {
        long now=System.nanoTime();
        while (!queue.isEmpty() && now-queue.peekFirst()>1000000000L) queue.removeFirst();
        return queue.size();
    }

    private void key(String label,int code,int x,int y,int w,int h,int color,int idle) {
        boolean pressed=code<0?Mouse.isButtonDown(-code-1):Keyboard.isKeyDown(code);
        drawRect(x,y,x+w,y+h,pressed?0xcc3a7bd5:idle);
        mc.fontRendererObj.drawStringWithShadow(label,x+(w-mc.fontRendererObj.getStringWidth(label))/2f,y+(h-8)/2f,color);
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
            if (step==0) box(Style.PANEL,"",161,58,538,368,-1);
            else box(Style.PANEL,"",70,58,720,368,-1);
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
                modules();
            }
            box(Style.MAIN,step==0?(first?"Skip setup":"Cancel"):"Back",step==0?194:94,375,122,30,0);
            box(Style.MAIN,step==2?"Finish":step==0 && preset==null?"Keep current":"Next",step==0?523:636,375,130,30,1);
        } finally {
            GlStateManager.enableAlpha(); GlStateManager.disableBlend(); GlStateManager.popMatrix();
        }
    }
    @Override protected void mouseClicked(int x,int y,int button) {
        int sx=x*factor, sy=y*factor;
        if (step==1 && selected[0]>=2 && (button==0 || button==1)
                && sx>=x0+px(260) && sx<x0+px(512) && sy>=y0+px(160) && sy<y0+px(340)) {
            (button==0?clicks:rightClicks).addLast(System.nanoTime());
            return;
        }
        if (button!=0) return;
        for (Hit hit:hits) if (hit.contains(sx,sy)) {
            choose(hit.action, sx>=hit.x+hit.w-px(34));
            return;
        }
    }

    private void choose(int action,boolean toggle) {
        hits.clear();
        if (step>0 && action>=2) {
            int index=selected[step-1];
            SetupDraft d=drafts[index];
            if (action>=100) {
                int row=(action-100)/2;
                if (d.control(row).type()==Setting.SettingType.COLOR) editingColor=row;
                else d.adjust(row,(action&1)==0?-1:1);
            } else if (action>=40 || action==6 || action==7) {
                int argb=d.number(d.control(editingColor).id());
                if (action>=40) argb=(argb&0xff000000)|SWATCHES[action-40];
                else {
                    int alpha=Math.max(0,Math.min(255,(argb>>>24)+(action==6?-13:13)));
                    argb=(argb&0xffffff)|(alpha<<24);
                }
                d.color(editingColor,argb);
            } else if (action>=20) {
                int i=action-20;
                selected[step-1]=i;
                drafts[i].enabled=!toggle || !drafts[i].enabled;
                page=0;
                editingColor=-1;
                clicks.clear();
                rightClicks.clear();
            } else if (action==2) page--;
            else if (action==3) page++;
            else if (action==4) d.reset();
            else if (action==5) editingColor=-1;
            if (index==0 && blockTexture!=0 && (action>=40 || action==4 || action==6 || action==7)) {
                TextureUtil.deleteTexture(blockTexture);
                blockTexture=0;
            }
            return;
        }
        page=0;
        editingColor=-1;
        if (action>=10) preset=Preset.values()[action-10];
        else if (action==0 && step>0) step--;
        else if (action==1 && step<2) step++;
        else {
            if (action==1) {
                if (preset!=null) preset.apply(mc);
                for(int i=0;i<IDS.length;i++) {
                    if (drafts[i]==null) continue;
                    drafts[i].commit();
                    VideoProfile.enable(IDS[i],drafts[i].enabled);
                }
                FabricModuleConfig.changed(); FabricModuleConfig.flush();
            }
            if (first) {VideoProfile.configured=true;VideoProfile.save();}
            mc.displayGuiScreen(parent);
        }
    }
    @Override protected void keyTyped(char c,int code) {
        if (code==Keyboard.KEY_ESCAPE || code==Keyboard.KEY_RETURN) {
            if (editingColor>=0) choose(5,false);
            else choose(code==Keyboard.KEY_ESCAPE?0:1,false);
        }
    }
    @Override public void onGuiClosed() {
        art.clear();
        if (blockTexture!=0) TextureUtil.deleteTexture(blockTexture);
        blockTexture=0;
        TextureUtil.deleteTexture(backdrop); backdrop=0;
    }
}
