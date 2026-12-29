package dev.aether.fabric.ui;

import dev.aether.fabric.mixin.WindowResize;
import net.minecraft.client.Minecraft;
import org.lwjgl.LWJGLException;
import org.lwjgl.opengl.Display;
import org.lwjgl.opengl.DisplayMode;
import java.util.*;

public final class VideoModes {
    private VideoModes() {}
    public static List<DisplayMode> available() {
        DisplayMode desktop=Display.getDesktopDisplayMode();
        Map<Long,DisplayMode> modes=new TreeMap<>();
        try {
            for (DisplayMode mode:Display.getAvailableDisplayModes()) {
                if (mode.getBitsPerPixel()!=desktop.getBitsPerPixel() || mode.getWidth()<640
                        || mode.getHeight()<480 || !mode.isFullscreenCapable()) continue;
                long key=((long)mode.getWidth()<<32)+mode.getHeight();
                DisplayMode prior=modes.get(key);
                if (prior==null || mode.getFrequency()>prior.getFrequency()) modes.put(key,mode);
            }
        } catch (LWJGLException e) { System.err.println("[Aether] Display modes: "+e); }
        modes.put(((long)desktop.getWidth()<<32)+desktop.getHeight(),desktop);
        return new ArrayList<>(modes.values());
    }
    public static DisplayMode match(int width,int height,DisplayMode fallback) {
        for (DisplayMode mode:available()) {
            if (mode.getWidth()==width && mode.getHeight()==height) return mode;
        }
        return fallback;
    }
    static String size(DisplayMode mode) { return mode.getWidth()+" x "+mode.getHeight(); }

    static void apply(Minecraft mc, DisplayMode selected) throws LWJGLException {
        boolean fullscreen=mc.isFullScreen();
        DisplayMode mode=fullscreen ? selected : new DisplayMode(selected.getWidth(),selected.getHeight());
        int w=mode.getWidth(), h=mode.getHeight();
        Display.setDisplayMode(mode);
        if (!fullscreen) Display.setLocation(-1,-1);
        ((WindowResize) mc).aether$resize(w,h);
        Display.setVSyncEnabled(mc.gameSettings.enableVsync);
    }
}
