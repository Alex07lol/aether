package dev.aether.fabric.ui;

import dev.aether.fabric.cosmetic.LocalLooks;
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
    private static final int PAGE = 6;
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
        return Math.min(2.5f, Math.min(width/836f, height/470f));
    }

    public GuiAetherCosmetics(GuiScreen parent) { this.parent = parent; }

    @Override
    public void initGui() {
        factor = new ScaledResolution(mc).getScaleFactor();
        scale = layoutScale(mc.displayWidth,mc.displayHeight);
        left = (mc.displayWidth - px(744))/2;
        top = (mc.displayHeight - px(428))/2;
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
        updatePreview();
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
        final Runnable action, secondary;
        Control(int x,int y,int w,int h,Runnable action) {
            this(x,y,w,h,action,null);
        }
        Control(int x,int y,int w,int h,Runnable action,Runnable secondary) {
            this.secondary=secondary;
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

    private LocalLooks local;
    private List<String> library;
    private int background;
    private float backgroundAspect;
    private CapeFrames equippedFrames;

    private int count() { return local == null ? capes.size() : library.size(); }

    private void switchTab(LocalLooks next) {
        local = next;
        details = false;
        mode = Mode.BROWSE;
        status = "";
        if (local == null) refresh(CapeManager.selected());
        else {
            library = local.library(mc);
            first = Math.max(0, library.indexOf(local.selected(mc))) / PAGE * PAGE;
        }
        yaw = next == LocalLooks.SKIN ? 158 : -22;
        dirty();
    }

    private BufferedImage preview() {
        if (details) return image(focus);
        if (module() == null || !module().isEnabled()) return null;
        return equippedFrames == null ? null : equippedFrames.current();
    }

    private void updatePreview() {
        equippedFrames = null;
        for (int i = 0; i < capes.size(); i++) {
            if (equipped(capes.get(i))) {
                image(i);
                equippedFrames = images.get(i);
                break;
            }
        }
    }

    private void tab(WardrobeArt art, String label, int x, LocalLooks type) {
        art.tab(label, x, local == type && !details);
        controls.add(new Control(x,36,68,33,()->switchTab(type)));
    }

    private void chooseLocal(String file) {
        try {
            local.equip(mc, file.equals(local.selected(mc)) ? "" : file);
        } catch (IOException | RuntimeException error) { status = "Could not equip this PNG"; }
    }

    private void choose(int index) {
        focus=index;
        Cape c=capes.get(index);
        if (equipped(c)) CapeManager.setSelection(c.id,false);
        else if (image(index)!=null) CapeManager.select(c.id);
        else status="Invalid cape";
        updatePreview();
    }

    private int paint() {
        WardrobeArt a = new WardrobeArt(scale,px(744),px(428));
        controls.clear();
        shareStatus = SharedCapes.status(mc);
        controls.add(new Control(709,2,30,30,()->mc.displayGuiScreen(parent)));
        a.icon(31,201,1);
        a.icon(251,201,2);
        controls.add(new Control(15,183,32,36,()->yaw-=45));
        controls.add(new Control(235,183,32,36,()->yaw+=45));
        a.text(mc.getSession().getUsername(),16,379,250,16,WHITE,true);
        a.text("Drag to rotate",16,403,250,11,MUTED,true);
        tab(a,"Capes",290,null);
        tab(a,"Skins",358,LocalLooks.SKIN);
        tab(a,"Wings",426,LocalLooks.WINGS);
        if (details) {
            button(a,649,40,78,"Back",()->{details=false; mode=Mode.BROWSE;});
            paintDetails(a);
        } else {
            if (count()>PAGE) {
                if (first>0) {
                    a.icon(550,52,1);
                    controls.add(new Control(538,40,24,24,()->page(-1)));
                }
                a.text((first/PAGE+1)+" / "+((count()+PAGE-1)/PAGE),565,52,42,11,MUTED,true);
                if (first+PAGE<count()) {
                    a.icon(622,52,2);
                    controls.add(new Control(610,40,24,24,()->page(1)));
                }
            }
            button(a,649,40,78,"+  Import",this::upload);
            for (int i=first; i<Math.min(first+PAGE,count()); i++) {
                int slot=i-first, bx=298+slot%3*147, by=83+slot/3*140;
                final int index=i;
                if (local == null) {
                    Cape cape=capes.get(i);
                    a.tile(image(i),cape.name,bx,by,equipped(cape),true);
                    controls.add(new Control(bx,by,136,132,()->choose(index),()->{
                        focus=index;
                        details=true;
                    }));
                } else {
                    String file=library.get(i);
                    BufferedImage thumb=null;
                    try { thumb=local.read(mc,file); } catch (IOException | RuntimeException ignored) {}
                    String label=file.isEmpty() ? (local==LocalLooks.SKIN ? "Account skin" : "No wings")
                            : file.substring(0,file.length()-4);
                    a.tile(thumb,thumb==null && !file.isEmpty() ? "Invalid PNG" : label,
                            bx,by,file.equals(local.selected(mc)),false);
                    controls.add(new Control(bx,by,136,132,()->chooseLocal(file)));
                }
            }
            if (local == null) {
                a.text("Share my cape",298,389,184,13,WHITE,false);
                a.text(status.isEmpty() ? (SharedCapes.autoShare() ? "Visible to other Aether players" : "Sharing disabled")
                        : status,298,407,310,11,MUTED,false);
                a.text(shareStatus,490,389,180,10,MUTED,true);
                a.toggle(SharedCapes.autoShare());
                controls.add(new Control(680,382,52,33,SharedCapes::toggleSharing));
            } else {
                a.text("Local only",298,389,180,13,WHITE,false);
                String hint=local==LocalLooks.SKIN ? "Import a classic 64 × 64 PNG skin"
                        : "Import a 128 × 64 transparent PNG with one wing per half";
                a.text(status.isEmpty() ? hint : status,298,407,428,11,MUTED,false);
            }
        }
        return a.finish();
    }

    private void paintDetails(WardrobeArt a) {
        Cape c=capes.get(focus);
        boolean valid=image(focus)!=null;
        a.text(c.name,310,115,406,20,WHITE,true);
        if (mode!=Mode.BROWSE) {
            a.box(337,170,352,34,false);
            a.text(mode==Mode.DELETE ? "Move to removed folder?" : name+"|",346,187,334,13,WHITE,true);
            button(a,337,222,170,"Cancel",()->mode=Mode.BROWSE);
            button(a,519,222,170,mode==Mode.DELETE ? "Confirm" : "Save",this::commit);
        } else {
            a.text(SharedCapes.autoShare() ? "Equipped capes are public, including imports."
                    : "New cape selections stay private.",304,148,418,12,MUTED,true);
            button(a,337,178,352,equipped(c) ? "Unequip" : "Equip",valid || equipped(c) ? ()->choose(focus) : null);
            button(a,337,216,112,"Rename",c.file==null ? null : ()->{name=c.name; mode=Mode.RENAME;});
            button(a,457,216,112,"Duplicate",valid ? ()->{name=c.name+" copy"; mode=Mode.COPY;} : null);
            button(a,577,216,112,"Delete",c.file==null ? null : ()->mode=Mode.DELETE);
            button(a,337,254,170,"Folder",()->{
                try { java.awt.Desktop.getDesktop().open(CapeManager.directory(mc)); }
                catch (IOException | RuntimeException error) { status="Open aether/capes manually"; }
            });
            button(a,519,254,170,"Rescan",()->refresh(c.id));
        }
        a.text(status.isEmpty() ? shareStatus : status,310,332,406,12,MUTED,true);
        a.text("Share my cape",298,399,220,13,WHITE,false);
        a.toggle(SharedCapes.autoShare());
        controls.add(new Control(680,382,52,33,SharedCapes::toggleSharing));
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
            if (local == null && !shareStatus.equals(SharedCapes.status(mc))) dirty();
            if (chrome==0) chrome=paint();
            if (mc.theWorld==null) {
                if (background == 0) {
                    BufferedImage scene=AetherMainMenuScreen.resourceImage("mountain-night.png");
                    backgroundAspect=scene.getWidth()/(float)scene.getHeight();
                    background=MenuArt.upload(scene);
                }
                int w=Math.max(mc.displayWidth,Math.round(mc.displayHeight*backgroundAspect));
                int h=Math.max(mc.displayHeight,Math.round(mc.displayWidth/backgroundAspect));
                MenuArt.blit(background,(mc.displayWidth-w)/2,(mc.displayHeight-h)/2,w,h);
            }
            drawRect(0,0,mc.displayWidth,mc.displayHeight,0x55060810);
            GlStateManager.enableBlend();
            GlStateManager.color(1,1,1,1);
            MenuArt.blit(chrome,left,top,px(744),px(428));
            for (Control c:controls) if (c.contains(x(mx),y(my))) {
                overlay.draw(MenuArt.Style.HIGHLIGHT,"",false,left+px(c.x),top+px(c.y),px(c.w),px(c.h),scale);
            }
            float zoom = LocalLooks.WINGS.texture(mc) == null ? 8.8f : 5.4f;
            player.draw(mc,preview(),left+px(141),top+px(205),scale*zoom,yaw,0);
        } finally {
            GlStateManager.enableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    private void page(int step) {
        int next=first+step*PAGE;
        if (picking || details || next<0 || next>=count()) return;
        images.clear();
        first=next;
        status="";
        dirty();
    }

    @Override
    public void mouseClicked(int mx,int my,int button) {
        if (picking || chrome==0) return;
        int x=x(mx), y=y(my);
        for (Control c:controls) if (c.contains(x,y)) {
            Runnable action = button == 0 ? c.action : button == 1 ? c.secondary : null;
            if (action == null) return;
            status="";
            dirty();
            action.run();
            return;
        }
        if (button==0 && x>=0 && x<282 && y>=34 && y<428) {
            dragging=true;
            drag=x;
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
        LocalLooks type=local;
        java.awt.EventQueue.invokeLater(() -> {
            File selected=null;
            try {
                FileDialog dialog=new FileDialog((Frame)null,type==null ? "Import a cape (PNG, .anim.png, GIF)" : "Import PNG",FileDialog.LOAD);
                try {
                    dialog.setFile(type==null ? "*.png;*.gif" : "*.png");
                    dialog.setAlwaysOnTop(true);
                    dialog.setVisible(true);
                    if (dialog.getFile()!=null) selected=new File(dialog.getDirectory(),dialog.getFile());
                } finally { dialog.dispose(); }
            } catch (RuntimeException error) {
                mc.addScheduledTask(() -> { status=type==null ? "Right-click a cape for Folder and Rescan" : "File picker unavailable"; dirty(); });
            } finally {
                File file=selected;
                mc.addScheduledTask(() -> {
                    picking=false;
                    if (file==null || mc.currentScreen!=this) return;
                    try {
                        String base=file.getName().replaceFirst("(?i)(\\.anim\\.png|\\.png|\\.gif)$","").replaceAll("[^\\p{L}0-9 _()-]","_");
                        if (type == null) {
                            refresh(CapeManager.importCape(mc,file,base));
                            details=true;
                        } else {
                            String id=type.add(mc,file,base);
                            switchTab(type);
                            first=library.indexOf(id)/PAGE*PAGE;
                            status="Imported "+id+" · Click to equip";
                        }
                    } catch (IOException | RuntimeException error) {
                        status="Invalid image or name already in use.";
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
        if (background!=0) TextureUtil.deleteTexture(background);
        background=0;
        player.release();
        overlay.clear();
        images.clear();
        equippedFrames=null;
        capes=null;
        local=null;
        details=dragging=false;
        controls.clear();
    }

    @Override
    public boolean doesGuiPauseGame() { return false; }
}
