package dev.aether.fabric.ui;

import dev.aether.fabric.cosmetic.CapeManager;
import dev.aether.fabric.cosmetic.CapeFrames;
import dev.aether.fabric.cosmetic.SharedCapes;
import dev.aether.fabric.cosmetic.CapeManager.Cape;
import dev.aether.module.AbstractModule;
import dev.aether.module.impl.graphics.CapeModule;
import java.awt.FileDialog;
import java.awt.Frame;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.texture.TextureUtil;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;
import org.lwjgl.opengl.GL11;
import static dev.aether.fabric.ui.WardrobeArt.*;

/** Click to toggle a cape, right-click for preview and sharing. */
public final class GuiAetherCosmetics extends GuiScreen {
    private static final int PAGE = 14;
    private final GuiScreen parent;
    private final WardrobePlayer player = new WardrobePlayer();
    private final Map<Integer,CapeFrames> images = new HashMap<>();
    private List<Cape> capes;
    private int first, focus, factor, left, top, chrome, drag;
    private float scale, yaw = -22;
    private boolean dragging, picking;
    private String status = "", name = "";
    private enum Mode { BROWSE, RENAME, COPY, DELETE }
    private Mode mode = Mode.BROWSE;

    public static float layoutScale(int width,int height) {
        return Math.min(width/420f, Math.min(height/252f, Math.max(1f, Math.min(width/1200f,height/700f))));
    }

    public GuiAetherCosmetics(GuiScreen parent) { this.parent = parent; }

    @Override
    public void initGui() {
        factor = new ScaledResolution(mc).getScaleFactor();
        scale = layoutScale(mc.displayWidth,mc.displayHeight);
        left = (mc.displayWidth - px(356))/2;
        top = (mc.displayHeight - px(194))/2;
        if (capes == null) refresh(CapeManager.selected());
        dirty();
    }

    private void dirty() {
        if (chrome != 0) TextureUtil.deleteTexture(chrome);
        chrome = 0;
    }

    private void refresh(String id) {
        capes = CapeManager.scan(mc);
        images.clear();
        focus = 0;
        for (int i=0;i<capes.size();i++) if (capes.get(i).id.equals(id)) focus = i;
        first = focus/PAGE*PAGE;
        mode = Mode.BROWSE;
        status = "";
        dirty();
    }

    private BufferedImage image(int index) {
        if (!images.containsKey(index)) {
            try {
                images.put(index,capes.get(index).frames());
            } catch (IOException error) {
                images.put(index,null);
            }
        }
        CapeFrames frames=images.get(index);
        return frames==null ? null : frames.current();
    }

    private int px(int value) { return Math.round(value*scale); }
    private int x(int mx) { return Math.round((mx*factor-left)/scale); }
    private int y(int my) { return Math.round((my*factor-top)/scale); }
    private AbstractModule module() { return AbstractModule.getModule(CapeModule.ID); }
    private boolean equipped(Cape cape) {
        return module() != null && module().isEnabled() && cape.id.equals(CapeManager.selected());
    }

    private String shareStatus="";
    private boolean details;
    private final MenuArt overlay = new MenuArt();
    private final java.util.List<Control> controls = new java.util.ArrayList<>();

    private static final class Control {
        final int x,y,w,h;
        final Runnable action;
        Control(int x,int y,int w,int h,Runnable action) {
            this.x=x; this.y=y; this.w=w; this.h=h; this.action=action;
        }
        boolean contains(int mx,int my) {
            return mx>=x && mx<x+w && my>=y && my<y+h;
        }
    }

    private void button(WardrobeArt a,int x,int y,int w,String label,Runnable action) {
        a.box(x,y,w,24,false);
        a.text(label,x,y+12,w,11,action==null ? DIM : WHITE,true);
        if (action!=null) controls.add(new Control(x,y,w,24,action));
    }

    private void icon(WardrobeArt a,int x,int id,Runnable action) {
        a.icon(x+12,170,id);
        controls.add(new Control(x,158,24,24,action));
    }

    private void choose(int index) {
        focus=index;
        Cape c=capes.get(index);
        if (equipped(c)) CapeManager.setSelection(c.id,false);
        else if (image(index)!=null) CapeManager.select(c.id);
        else status="Invalid cape";
    }

    private int paint() {
        WardrobeArt a=new WardrobeArt(scale,px(356),px(194));
        controls.clear();
        shareStatus=SharedCapes.status(mc);
        if (details) {
            paintDetails(a);
        } else {
            for (int i=first;i<Math.min(first+PAGE,capes.size());i++) {
                int slot=i-first, bx=14+slot%7*48, by=13+slot/7*72;
                final int index=i;
                a.banner(image(i),bx,by,equipped(capes.get(i)));
                controls.add(new Control(bx,by,40,64,()->choose(index)));
            }
            if (first>0) icon(a,10,1,()->page(-1));
            if (first+PAGE<capes.size()) icon(a,39,2,()->page(1));
            Cape c=capes.get(focus);
            String label=equipped(c) ? c.name : "Select a cape";
            a.text(status.isEmpty() ? label : status,67,170,183,11,MUTED,true);
            icon(a,260,11,this::upload);
            icon(a,289,3,()->details=true);
            icon(a,318,0,()->mc.displayGuiScreen(parent));
        }
        return a.finish();
    }

    private void paintDetails(WardrobeArt a) {
        Cape c=capes.get(focus);
        boolean valid=image(focus)!=null;
        a.text(c.name,111,22,229,14,WHITE,true);
        if (mode!=Mode.BROWSE) {
            a.box(112,54,228,29,false);
            a.text(mode==Mode.DELETE ? "Move to removed folder?" : name+"|",118,68,216,12,WHITE,true);
            button(a,112,97,110,"Cancel",()->mode=Mode.BROWSE);
            button(a,230,97,110,mode==Mode.DELETE ? "Confirm" : "Save",this::commit);
            a.text(status,111,149,229,11,MUTED,true);
            return;
        }
        boolean allowed=SharedCapes.canPublish(mc);
        a.text(status.isEmpty() ? shareStatus : status,111,43,229,11,BLUE,true);
        a.text(SharedCapes.offline(mc) ? "Public on offline servers until removed." : "Public until removed or replaced.",111,60,229,10,MUTED,true);
        button(a,112,74,110,"Share cape",allowed && valid ? ()->SharedCapes.publish(mc,c,images.get(focus)) : null);
        button(a,230,74,110,"Remove shared",allowed ? ()->SharedCapes.publish(mc,null,null) : null);
        button(a,112,106,72,"Rename",c.file==null ? null : ()->{name=c.name; mode=Mode.RENAME;});
        button(a,190,106,72,"Duplicate",valid ? ()->{name=c.name+" copy"; mode=Mode.COPY;} : null);
        button(a,268,106,72,"Delete",c.file==null ? null : ()->mode=Mode.DELETE);
        button(a,112,138,72,"Folder",()->{
            try { java.awt.Desktop.getDesktop().open(CapeManager.directory(mc)); }
            catch (IOException | RuntimeException error) { status="Open aether/capes manually"; }
        });
        button(a,190,138,72,"Rescan",()->refresh(c.id));
        button(a,268,138,72,"Back",()->details=false);
    }

    @Override
    public void drawScreen(int mx,int my,float delta) {
        if (dragging) {
            yaw+=x(mx)-drag;
            drag=x(mx);
            dragging=Mouse.isButtonDown(0);
        }
        GlStateManager.pushMatrix();
        try {
            GlStateManager.scale(1f/factor,1f/factor,1f);
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableAlpha();
            GlStateManager.color(1,1,1,1);
            if (details && !shareStatus.equals(SharedCapes.status(mc))) dirty();
            if (chrome==0) chrome=paint();
            if (mc.theWorld==null) {
                AetherTheme t = AetherTheme.current();
                int bg = t == AetherTheme.GRAPHITE ? 0xff061423 : ((t.bg & 0x00FFFFFF) | 0xFF000000);
                drawRect(0,0,mc.displayWidth,mc.displayHeight,bg);
                GlStateManager.enableBlend();
                GlStateManager.color(1,1,1,1);
            }
            MenuArt.blit(chrome,left,top,px(356),px(194));
            for (Control c:controls) if (c.contains(x(mx),y(my))) {
                overlay.draw(MenuArt.Style.HIGHLIGHT,"",false,left+px(c.x),top+px(c.y),px(c.w),px(c.h),scale);
            }
            if (details) player.draw(mc,image(focus),left+px(57),top+px(96),scale*4.35f,yaw,0);
        } finally {
            GlStateManager.enableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private void page(int step) {
        int next=first+step*PAGE;
        if (details || next<0 || next>=capes.size()) return;
        images.clear();
        first=focus=next;
        status="";
        dirty();
    }

    @Override
    public void mouseClicked(int mx,int my,int button) {
        if (picking || chrome==0) return;
        int x=x(mx), y=y(my);
        if (details && button==0 && x>=0 && x<108 && y>=0 && y<194) {
            dragging=true;
            drag=x;
            return;
        }
        for (Control c:controls) if (c.contains(x,y)) {
            if (button==1 && !details && c.h==64) {
                focus=first+(c.y-13)/72*7+(c.x-14)/48;
                details=true;
            } else if (button!=0) return;
            status="";
            dirty();
            if (button==0) c.action.run();
            return;
        }
    }

    private void commit() {
        Cape cape=capes.get(focus);
        boolean selected=cape.id.equals(CapeManager.selected());
        try {
            if (mode==Mode.DELETE) {
                cape.archive(mc);
                if (selected) CapeManager.setSelection("midnight",false);
                refresh(CapeManager.selected());
                status="Moved to aether/capes/removed";
            } else {
                String id=mode==Mode.COPY ? cape.copy(mc,name) : cape.rename(mc,name);
                if (selected && mode==Mode.RENAME) CapeManager.setSelection(id,module().isEnabled());
                refresh(id);
            }
        } catch (IOException | RuntimeException error) {
            status="Cannot save. Check the name and try again.";
        }
    }

    private void upload() {
        picking=true;
        java.awt.EventQueue.invokeLater(() -> {
            File selected=null;
            try {
                FileDialog dialog=new FileDialog((Frame)null,"Import a cape (PNG, .anim.png, GIF)",FileDialog.LOAD);
                try {
                    dialog.setFile("*.png;*.gif");
                    dialog.setAlwaysOnTop(true);
                    dialog.setVisible(true);
                    if (dialog.getFile()!=null) selected=new File(dialog.getDirectory(),dialog.getFile());
                } finally { dialog.dispose(); }
            } catch (RuntimeException error) {
                mc.addScheduledTask(() -> { status="Use Folder and Rescan to import a cape."; dirty(); });
            } finally {
                File file=selected;
                mc.addScheduledTask(() -> {
                    picking=false;
                    if (file==null || mc.currentScreen!=this) return;
                    try {
                        String base=file.getName().replaceFirst("(?i)(\\.anim\\.png|\\.png|\\.gif)$","").replaceAll("[^\\p{L}0-9 _()-]","_");
                        refresh(CapeManager.importCape(mc,file,base));
                    } catch (IOException | RuntimeException error) {
                        status="Invalid cape or name already in use.";
                        dirty();
                    }
                });
            }
        });
    }

    @Override
    public void handleMouseInput() {
        int wheel=Mouse.getEventDWheel();
        if (wheel!=0) page(wheel>0 ? -1 : 1);
        super.handleMouseInput();
    }

    @Override
    protected void keyTyped(char character,int keyCode) {
        if (picking) return;
        if (mode!=Mode.BROWSE) {
            if (keyCode==Keyboard.KEY_ESCAPE) mode=Mode.BROWSE;
            else if (keyCode==Keyboard.KEY_RETURN) commit();
            else if (keyCode==Keyboard.KEY_BACK && !name.isEmpty()) name=name.substring(0,name.length()-1);
            else if (isCtrlKeyDown() && keyCode==Keyboard.KEY_A) name="";
            else if (name.length()<48 && (Character.isLetterOrDigit(character) || " _()-".indexOf(character)>=0)) name+=character;
            dirty();
        } else if (keyCode==Keyboard.KEY_ESCAPE && details) {
            details=false;
            status="";
            dirty();
        } else if (keyCode==Keyboard.KEY_ESCAPE || keyCode==Keyboard.KEY_RSHIFT) mc.displayGuiScreen(parent);
        else if (keyCode==Keyboard.KEY_RIGHT) page(1);
        else if (keyCode==Keyboard.KEY_LEFT) page(-1);
        else super.keyTyped(character,keyCode);
    }

    @Override
    public void onGuiClosed() {
        dirty();
        player.release();
        overlay.clear();
        images.clear();
        controls.clear();
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
