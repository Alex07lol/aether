package dev.aether.fabric.ui;

import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import static dev.aether.fabric.ui.ThemeArt.*;
import static dev.aether.fabric.ui.AetherTheme.*;

final class AppearanceScreen extends GuiScreen implements WorldCover {
    private static final AetherTheme[] PRESETS={GRAPHITE,MIDNIGHT,FOREST,MOCHA,FROST,ROSE,
            MONOCHROME,CRIMSON,EMERALD,AMETHYST,NORDIC};
    private static final String[] TABS={"Palette","Type","Backdrop","Effects","Startup"};
    private static final String[] FONTS={"Default","Dialog","Serif","Monospaced","SansSerif"};
    private static final int[] SWATCHES={GRAPHITE.defaultAccent(),0xffff883e,0xff55e8ad,0xff86c6ff,0xffbc90ff};
    private final GuiScreen parent;
    private final List<Control> controls=new ArrayList<>();
    private final MenuArt hover=new MenuArt();
    private Appearance draft;
    private int tab,page,left,top,factor,texture,backdrop;
    private float scale;
    private boolean dirty=true;
    private String notice="", edit="", buffer="";
    private BufferedImage canvas,scene,preview;
    private MenuBackdrop media;
    private long mediaDue;
    private IntConsumer drag;
    private StartupArt startupArt;
    private BufferedImage startupFrame;
    private long introStart, nextFrame;
    private static final StartupSplash.Stage[] STAGES=StartupSplash.Stage.values();
    private int introTexture;
    private static final String[] INTROS={"Assemble","Reveal","Static","Off"};

    private static final class Control {
        final int x,y,w,h;
        final IntConsumer action;
        Control(int x,int y,int w,int h,IntConsumer action) {
            this.x=x; this.y=y; this.w=w; this.h=h; this.action=action;
        }
    }

    AppearanceScreen(GuiScreen parent) { this.parent=parent; }
    @Override public boolean coversWorld() { return true; }
    private int px(int v) { return Math.round(v*scale); }
    private int localX(int mx) { return Math.round((mx*factor-left)/scale); }

    @Override public void initGui() {
        factor=new ScaledResolution(mc).getScaleFactor();
        scale=Math.min(2.5f,Math.min(mc.displayWidth/840f,mc.displayHeight/474f));
        left=(mc.displayWidth-px(760))/2;
        top=(mc.displayHeight-px(430))/2;
        if(texture!=0) TextureUtil.deleteTexture(texture);
        texture=0;
        canvas=new BufferedImage(px(760),px(430),BufferedImage.TYPE_INT_ARGB);
        if(scene==null) scene=AetherMainMenuScreen.resourceImage("mountain-night.png");
        if(draft==null) {
            draft=Appearance.current.copy();
            draft.palette=AetherTheme.current().label;
        }
        drag=null;
        page=Arrays.asList(PRESETS).indexOf(fromLabel(draft.palette))/6;
        dirty=true;
        reloadPreview();
        restartIntro();
    }

    private void reloadPreview() {
        if(media!=null) media.close();
        media=null;
        preview=scene;
        mediaDue=draft.background.isEmpty() && draft.blur==0 ? 0 : System.currentTimeMillis()+160;
        dirty=true;
    }

    private void updatePreview() {
        if(mediaDue!=0 && System.currentTimeMillis()>=mediaDue) {
            mediaDue=0;
            Appearance still=draft.copy();
            still.duration=0;
            media=new MenuBackdrop();
            media.start(mc.mcDataDir,still,scene);
        }
        if(media!=null && media.frame!=null) {
            preview=media.frame;
            media.close();
            media=null;
            dirty=true;
        }
    }

    private Control hit(int mx,int my) {
        int x=localX(mx),y=Math.round((my*factor-top)/scale);
        for(Control c:controls) if(x>=c.x && x<c.x+c.w && y>=c.y && y<c.y+c.h) return c;
        return null;
    }

    @Override public void drawScreen(int mx,int my,float dt) {
        if(drag!=null) {
            if(Mouse.isButtonDown(0)) drag.accept(localX(mx));
            else drag=null;
        }
        updatePreview();
        GlStateManager.pushMatrix();
        try {
            GlStateManager.scale(1f/factor,1f/factor,1f);
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableAlpha();
            GlStateManager.color(1,1,1,1);
            if(backdrop==0) backdrop=MenuArt.upload(scene);
            float k=Math.max(mc.displayWidth/(float)scene.getWidth(),mc.displayHeight/(float)scene.getHeight());
            int w=Math.round(scene.getWidth()*k), h=Math.round(scene.getHeight()*k);
            MenuArt.blit(backdrop,(mc.displayWidth-w)/2,(mc.displayHeight-h)/2,w,h);
            drawRect(0,0,mc.displayWidth,mc.displayHeight,0x66040810);
            GlStateManager.enableBlend();
            GlStateManager.color(1,1,1,1);
            if(dirty) {
                paint();
                if(texture==0) texture=MenuArt.upload(canvas);
                else TextureUtil.uploadTextureImageSub(texture,canvas,0,0,true,false);
                dirty=false;
            }
            MenuArt.blit(texture,left,top,px(760),px(430));
            if(tab==4 && startupArt!=null) drawIntro();
            Control c=hit(mx,my);
            if(c!=null && drag==null) hover.draw(MenuArt.Style.HIGHLIGHT,"",false,
                    left+px(c.x),top+px(c.y),px(c.w),px(c.h),scale);
        } finally {
            GlStateManager.enableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private void add(int x,int y,int w,int h,Runnable action) {
        controls.add(new Control(x,y,w,h,button->{ if(button==0) action.run(); }));
    }

    private void button(ThemeArt art,int x,int y,int width,String label,boolean primary,Runnable action) {
        art.box(x,y,width,25,5,primary ? art.accent : 0x0affffff,primary ? 0 : LINE);
        art.text(label,x+4,y+12,width-8,12,primary ? art.ink : WHITE,true);
        add(x,y,width,25,action);
    }

    private void paint() {
        controls.clear();
        ThemeArt art=new ThemeArt(canvas,scale,draft);
        if(tab==4) {
            art.box(16,73,311,233,8,0xff090d14,LINE);
            if(draft.intro==Appearance.Intro.OFF)
                art.text("Startup window disabled",16,190,311,13,MUTED,true);
            art.text("Accent colour",16,324,150,13,WHITE,false);
        } else art.preview(draft,preview);
        add(727,3,29,28,()->mc.displayGuiScreen(parent));
        for(int i=0;i<TABS.length;i++) {
            int x=352+i*79;
            final int index=i;
            art.text(TABS[i],x,48,76,12,i==tab ? WHITE : MUTED,true);
            if(i==tab) art.box(x+8,62,60,2,1,art.accent,0);
            add(x,34,76,29,()->{tab=index;restartIntro();});
        }
        int accent=art.accent;
        for(int i=0;i<SWATCHES.length;i++) {
            int x=33+40*i, rgb=SWATCHES[i];
            if(accent==rgb) {
                art.dot(x,354,32,WHITE);
                art.dot(x,354,29,0xff11141c);
            }
            art.dot(x,354,25,rgb);
            add(x-15,339,30,30,()->{draft.accent=hex(rgb);restartIntro();});
        }
        art.line(226,342,226,366,LINE);
        field(art,"accent",243,341,84,hex(accent));
        switch(tab) {
            case 0: palette(art); break;
            case 1: typography(art); break;
            case 2: backdrop(art); break;
            case 3: effects(art); break;
            case 4: startup(art); break;
        }
        button(art,16,393,77,"Import",false,this::load);
        button(art,101,393,77,"Export",false,()->save(false));
        art.text(notice,190,406,380,10,MUTED,true);
        button(art,584,393,58,"Reset",false,()->{
            draft=new Appearance();
            select(GRAPHITE);
            restartIntro();
            page=0;
            reloadPreview();
        });
        button(art,651,393,93,"Apply theme",true,()->save(true));
        art.finish();
    }

    private void select(AetherTheme t) {
        draft.palette=t.label;
        draft.surface="";
        draft.accent="";
    }

    private void palette(ThemeArt a) {
        for(int i=page*6;i<Math.min(PRESETS.length,page*6+6);i++) {
            int x=352+i%3*133,y=77+i%6/3*110;
            AetherTheme t=PRESETS[i];
            a.sample(t,x,y,fromLabel(draft.palette)==t);
            add(x,y,126,102,()->select(t));
        }
        a.line(352,304,744,304,LINE);
        a.box(515,294,66,20,5,0xff161a23,LINE);
        a.text("‹   "+(page+1)+" / 2   ›",515,304,66,11,MUTED,true);
        add(515,294,66,20,()->page=1-page);
        slider(a,326,"Opacity",draft.opacity,40,100,"%",v->draft.opacity=v);
        slider(a,357,"Corner radius",draft.radius,0,16," px",v->draft.radius=v);
    }

    private void typography(ThemeArt a) {
        row(a,105,"Font family",draft.family,d->{
            int index=Arrays.asList(FONTS).indexOf(draft.family);
            draft.family=FONTS[Math.floorMod(index+d,FONTS.length)];
        });
        slider(a,158,"Type size",draft.size,85,110,"%",v->draft.size=v);
        row(a,211,"Weight",draft.bold ? "Bold" : "Regular",d->draft.bold=!draft.bold);
        row(a,264,"Spacing",new String[]{"Compact","Normal","Spacious"}[draft.density],
                d->draft.density=Math.floorMod(draft.density+d,3));
        a.text("Click to cycle forward, right-click to go back",352,332,392,11,MUTED,true);
    }

    private void backdrop(ThemeArt a) {
        a.text("Menu background",352,94,390,13,WHITE,false);
        a.text(draft.background.isEmpty() ? "Default" : new File(draft.background).getName(),352,119,388,12,MUTED,false);
        button(a,352,139,140,"Paste file path",false,()->{
            File file=new File(getClipboardString().trim().replace("\"",""));
            if(!file.isAbsolute() || !file.isFile() || !file.getName().matches("(?i).+\\.(png|jpe?g|gif|bmp|mp4|webm|mov|mkv|avi)")) { notice="Copy an absolute image or video path first"; return; }
            draft.background=file.getAbsolutePath();
            reloadPreview();
        });
        button(a,502,139,100,"Default",false,()->{ draft.background=""; reloadPreview(); });
        slider(a,201,"Blur",draft.blur,0,20," px",v->{draft.blur=v;reloadPreview();});
        slider(a,244,"Blur passes",draft.quality,1,3,"",v->{draft.quality=v;reloadPreview();});
        a.text("Surface colour",352,294,210,12,WHITE,false);
        field(a,"surface",616,281,126,hex(fromLabel(draft.palette).background(draft)));
        a.text("Video previews show the first frame. Right-click a colour to clear it.",352,348,390,11,MUTED,false);
    }

    private void startup(ThemeArt a) {
        row(a,100,"Animation",INTROS[draft.intro.ordinal()],d->{
            Appearance.Intro[] modes=Appearance.Intro.values();
            draft.intro=modes[Math.floorMod(draft.intro.ordinal()+d,modes.length)];
        });
        row(a,151,"Startup palette",draft.startupPalette.isEmpty() ? "Follow client" : draft.startupPalette,d->{
            int index=draft.startupPalette.isEmpty() ? 0 : Arrays.asList(PRESETS).indexOf(fromLabel(draft.startupPalette))+1;
            index=Math.floorMod(index+d,PRESETS.length+1);
            draft.startupPalette=index==0 ? "" : PRESETS[index-1].label;
        });
        row(a,202,"Frame limit",draft.startupFps+" FPS",d->draft.startupFps=draft.startupFps==60 ? 30 : 60);
        row(a,253,"Loading stages",draft.startupDetails ? "Shown" : "Hidden",d->draft.startupDetails=!draft.startupDetails);
        if(draft.intro!=Appearance.Intro.OFF)
            button(a,352,294,130,"Replay preview",false,this::restartIntro);
        a.text(draft.startupPalette.isEmpty() ? "Uses your client accent and surface colours."
                : "The startup palette overrides the client colours.",352,348,390,11,MUTED,false);
    }

    private void restartIntro() {
        startupArt=null;
        if(tab!=4 || draft==null || draft.intro==Appearance.Intro.OFF) return;
        startupArt=new StartupArt(draft);
        if(startupFrame==null) startupFrame=new BufferedImage(640,360,BufferedImage.TYPE_INT_ARGB);
        introStart=System.nanoTime();
        nextFrame=0;
    }

    // Only this small texture changes during replay. The surrounding menu stays cached.
    private void drawIntro() {
        long now=System.nanoTime();
        if(now>=nextFrame) {
            double time=(now-introStart)*1e-9;
            double fraction=StartupArt.ease(time/3.5);
            StartupSplash.Stage stage=StartupSplash.Stage.START;
            for(StartupSplash.Stage candidate:STAGES)
                if(candidate.fraction<=fraction) stage=candidate;
            java.awt.Graphics2D g=startupFrame.createGraphics();
            try { startupArt.paint(g,time,fraction,stage.label); }
            finally { g.dispose(); }
            if(introTexture==0) introTexture=MenuArt.upload(startupFrame);
            else TextureUtil.uploadTextureImageSub(introTexture,startupFrame,0,0,true,false);
            nextFrame=time>=3.5 ? Long.MAX_VALUE : now+1000000000L/draft.startupFps;
        }
        MenuArt.blit(introTexture,left+px(17),top+px(103),px(309),px(174));
    }

    private void effects(ThemeArt a) {
        slider(a,93,"Shadow",draft.shadow,0,80,"%",v->draft.shadow=v);
        slider(a,130,"Spread",draft.spread,0,6," px",v->draft.spread=v);
        slider(a,167,"Softness",draft.softness,0,8," px",v->draft.softness=v);
        slider(a,204,"Transition",draft.duration,0,300," ms",v->draft.duration=v);
        row(a,248,"Easing",draft.ease ? "Ease out" : "Linear",d->draft.ease=!draft.ease);
        row(a,294,"Menu clock",draft.clock ? "On" : "Off",d->draft.clock=!draft.clock);
        row(a,340,"Minimal menu",draft.minimal ? "On" : "Off",d->draft.minimal=!draft.minimal);
    }

    private void row(ThemeArt a,int y,String label,String value,IntConsumer action) {
        a.box(352,y-18,390,36,6,0x08ffffff,LINE);
        a.text(label,365,y,170,12,WHITE,false);
        a.text(value,547,y,172,12,MUTED,true);
        a.text("›",716,y,20,14,WHITE,true);
        controls.add(new Control(352,y-18,390,36,b->{action.accept(b==1 ? -1 : 1); if(tab==4) restartIntro();}));
    }

    private void slider(ThemeArt a,int y,String label,int value,int min,int max,String suffix,IntConsumer setter) {
        int pos=Math.round(243f*(value-min)/(max-min));
        a.text(label,352,y,99,12,WHITE,false);
        a.box(453,y-1,243,3,2,0xff555966,0);
        a.box(453,y-1,pos,3,2,a.accent,0);
        a.dot(453+pos,y,11,WHITE);
        a.text(value+suffix,700,y,48,11,WHITE,true);
        controls.add(new Control(446,y-11,257,22,b->{
            if(b!=0) return;
            drag=new IntConsumer() {
                int last=value;
                public void accept(int x) {
                    int n=min+Math.round(Math.max(0,Math.min(243,x-453))*(max-min)/243f);
                    if(n!=last) { setter.accept(n); last=n; dirty=true; }
                }
            };
        }));
    }

    private static String hex(int rgb) {
        return String.format(java.util.Locale.ROOT,"%06X",rgb & 0xffffff);
    }

    private void field(ThemeArt a,String key,int x,int y,int w,String value) {
        boolean active=edit.equals(key);
        a.box(x,y,w,26,5,0xff10131a,active ? a.accent : LINE);
        a.text("#"+(active ? buffer+"|" : value),x,y+13,w,12,WHITE,true);
        controls.add(new Control(x,y,w,26,b->{
            edit=key;
            buffer="";
            if(b==1) setColor("");
            else notice="Type six hex digits or paste a colour. Right-click to clear.";
        }));
    }

    private void setColor(String value) {
        if(edit.equals("accent")) draft.accent=value;
        else draft.surface=value;
        restartIntro();
        edit="";
        notice="";
    }

    @Override protected void keyTyped(char c,int key) {
        if(edit.isEmpty()) {
            if(key==Keyboard.KEY_ESCAPE) mc.displayGuiScreen(parent);
            return;
        }
        dirty=true;
        if(key==Keyboard.KEY_ESCAPE) { edit=""; notice=""; }
        else if(key==Keyboard.KEY_BACK && !buffer.isEmpty()) buffer=buffer.substring(0,buffer.length()-1);
        else if(isCtrlKeyDown() && key==Keyboard.KEY_V) {
            try { setColor(Appearance.color(getClipboardString())); }
            catch(IllegalArgumentException invalid) { notice="Paste #RRGGBB, rgb 32,64,128 or hsv 210,75,80"; }
        } else if(Character.digit(c,16)>=0 && c<128) {
            buffer+=Character.toUpperCase(c);
            if(buffer.length()==6) setColor(buffer);
        } else if(key==Keyboard.KEY_RETURN) notice="Enter all six hex digits";
    }

    @Override protected void mouseClicked(int mx,int my,int button) {
        if(button>1 || scale<=0) return;
        Control control=hit(mx,my);
        drag=null;
        edit="";
        notice="";
        dirty=true;
        if(control!=null) {
            control.action.accept(button);
            if(drag!=null) drag.accept(localX(mx));
        }
    }

    private void load() {
        try {
            Appearance imported=Appearance.read(Appearance.root.resolve("theme.properties"),false);
            imported.background=draft.background;
            imported.palette=fromLabel(imported.palette).label;
            draft=imported;
            restartIntro();
            page=Arrays.asList(PRESETS).indexOf(fromLabel(draft.palette))/6;
            reloadPreview();
            notice="Imported aether/theme.properties into preview";
        } catch(IOException | IllegalArgumentException e) { notice="Cannot read aether/theme.properties"; }
    }

    private void save(boolean apply) {
        try {
            draft.save(apply);
            if(apply) {
                Appearance.apply(draft.copy());
                mc.displayGuiScreen(parent);
            } else notice="Exported preview to aether/theme.properties";
        } catch(IOException e) { notice="Could not save the theme in the aether folder"; }
    }

    @Override public void onGuiClosed() {
        if(media!=null) media.close();
        media=null;
        if(texture!=0) TextureUtil.deleteTexture(texture);
        if(backdrop!=0) TextureUtil.deleteTexture(backdrop);
        if(introTexture!=0) TextureUtil.deleteTexture(introTexture);
        texture=backdrop=introTexture=0;
        startupFrame=null;
        startupArt=null;
        canvas=scene=preview=null;
        controls.clear();
        hover.clear();
        drag=null;
        draft=null;
    }
}
