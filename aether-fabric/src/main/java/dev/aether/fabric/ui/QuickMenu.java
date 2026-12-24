package dev.aether.fabric.ui;

import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;
import org.lwjgl.opengl.GL11;

/** Two translucent controls over the live world, with no screen-wide dimmer. */
public final class QuickMenu extends GuiScreen {
    private final MenuArt art = new MenuArt();
    private int factor, w, h, left, top, gap;
    private float scale;

    @Override
    public void initGui() {
        factor = new ScaledResolution(mc).getScaleFactor();
        scale = Math.min(mc.displayWidth/860f, mc.displayHeight/484f);
        w = Math.round(42*scale);
        h = Math.round(42*scale);
        gap = Math.round(8*scale);
        left = (mc.displayWidth-2*w-gap)/2;
        top = (mc.displayHeight-h)/2;
    }

    public void clickShortcut(int index) {
        mouseClicked((left + index*(w+gap) + w/2)/factor, (top+h/2)/factor, 0);
    }

    private int hit(int x, int y) {
        int dx = x*factor-left, dy = y*factor-top;
        if (dy < 0 || dy >= h || dx < 0) return -1;
        if (dx < w) return 0;
        return dx >= w+gap && dx < 2*w+gap ? 1 : -1;
    }

    @Override
    public void drawScreen(int x, int y, float delta) {
        int hover = hit(x,y);
        GlStateManager.pushMatrix();
        try {
            GlStateManager.scale(1f/factor,1f/factor,1f);
            GlStateManager.enableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.blendFunc(GL11.GL_SRC_ALPHA,GL11.GL_ONE_MINUS_SRC_ALPHA);
            GlStateManager.disableAlpha();
            GlStateManager.color(1,1,1,1);
            int pad = Math.round(8*scale);
            art.draw(MenuArt.Style.TRAY,"",false,left-pad,top-pad,2*w+gap+2*pad,h+2*pad,scale);
            art.draw(MenuArt.Style.CAPE,"",hover==0,left,top,w,h,scale*1.5f);
            art.draw(MenuArt.Style.MODS,"",hover==1,left+w+gap,top,w,h,scale*1.5f);
        } finally {
            GlStateManager.enableAlpha();
            GlStateManager.disableBlend();
            GlStateManager.popMatrix();
        }
    }

    @Override
    public void mouseClicked(int x, int y, int button) {
        if (button != 0) return;
        int index = hit(x,y);
        if (index == 0) mc.displayGuiScreen(new GuiAetherCosmetics(this));
        if (index == 1) mc.displayGuiScreen(new AetherModsScreen(this));
    }

    @Override
    protected void keyTyped(char c, int key) {
        if (key == Keyboard.KEY_ESCAPE || key == Keyboard.KEY_RSHIFT) mc.displayGuiScreen(null);
    }

    @Override public boolean doesGuiPauseGame() { return false; }
    @Override public void onGuiClosed() { art.clear(); }
}
