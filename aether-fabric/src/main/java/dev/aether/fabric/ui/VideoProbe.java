package dev.aether.fabric.ui;

import dev.aether.fabric.graphics.VideoProfile;
import dev.aether.module.AbstractModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiVideoSettings;
import net.minecraft.util.ScreenShotHelper;

/** Explicit disposable-profile integration check. */
public final class VideoProbe {
    private static int tick, width;
    private static boolean overlay;
    private static void shot(Minecraft mc,String name) {
        ScreenShotHelper.saveScreenshot(mc.mcDataDir,name+".png",mc.displayWidth,mc.displayHeight,mc.getFramebuffer());
    }
    private static void click(Minecraft mc,int x,int y) {
        VideoSetup s=(VideoSetup)mc.currentScreen;
        s.mouseClicked(x*s.width/860,y*s.height/484,0);
    }
    public static void tick(Minecraft mc) {
        if (!new java.io.File(mc.mcDataDir,".setup-test").exists()) return;
        if (tick==0 && !(mc.currentScreen instanceof VideoSetup)) return;
        tick++;
        if (tick==28) {
            shot(mc,"welcome");
            overlay=AbstractModule.getModule("block_overlay").isEnabled();
            click(mc,310,221);
        }
        if (tick==31 || tick==47 || tick==61) click(mc,575,390);
        if (tick==35) click(mc,300,178);
        if (tick==36) click(mc,300,226);
        if (tick==37) click(mc,300,274);
        if (tick==38) click(mc,300,322);
        if (tick==43) shot(mc,"combat");
        if (tick==54) shot(mc,"hud");
        if (tick==72) {
            if (AbstractModule.getModule("block_overlay").isEnabled()==overlay || !VideoProfile.configured
                    || VideoProfile.Option.TREES.get()!=2 || mc.gameSettings.clouds!=0) throw new AssertionError("setup");
            mc.displayGuiScreen(new GuiVideoSettings(mc.currentScreen,mc.gameSettings));
        }
        if (tick==82) {
            shot(mc,"video");
            GuiAetherVideoSettings video=(GuiAetherVideoSettings)mc.currentScreen;
            video.verifyClick("Clouds:");
            video.verifyClick("Trees:");
            if (mc.gameSettings.clouds!=1 || VideoProfile.Option.TREES.get()!=3) throw new AssertionError("quality");
            video.verifyClick("Graphics:");
            video.verifyClick("World Resolution:");
            video.verifyClick("Dynamic Lights:");
            video.verifyClick("Smooth Lighting:");
            if (!mc.gameSettings.fancyGraphics || VideoProfile.Option.SCALE.get()!=25
                    || !AbstractModule.getModule("dynamic_lights").isEnabled() || mc.gameSettings.ambientOcclusion!=2)
                throw new AssertionError("main settings");
            video.verifyClick("Details...");
        }
        if (tick==86) shot(mc,"details");
        if (tick==90) {
            GuiAetherVideoSettings video=(GuiAetherVideoSettings)mc.currentScreen;
            video.verifyClick("Water:");
            video.verifyClick("Rain & Snow:");
            video.verifyClick("Biome Blend:");
            video.verifyClick("Entity Distance:");
            video.verifyClick("Cloud Height:");
            video.verifyClick("Dropped Items:");
            video.verifyClick("Translucent Blocks:");
            video.verifyClick("Vignette:");
            video.verifyClick("Fog:");
            video.verifyClick("Particles:");
            video.verifyClick("Entity Shadows:");
            if (VideoProfile.Option.DISTANCE.get()!=25 || VideoProfile.Option.HEIGHT.get()!=-64
                    || VideoProfile.Option.BLEND.get()!=1 || VideoProfile.Option.WEATHER.get()!=3
                    || VideoProfile.Option.WATER.get()!=0 || VideoProfile.Option.ITEMS.get()!=0
                    || VideoProfile.Option.TRANSLUCENT.get()!=1 || VideoProfile.Option.VIGNETTE.get()!=2
                    || VideoProfile.Option.FOG.get()!=2 || mc.gameSettings.particleSetting!=2 || !mc.gameSettings.entityShadows)
                throw new AssertionError("detail settings");
            video.keyTyped(' ',1);
            video.verifyClick("Quality...");
        }
        if (tick==92) shot(mc,"quality");
        if (tick==96) {
            GuiAetherVideoSettings video=(GuiAetherVideoSettings)mc.currentScreen;
            video.verifyClick("Better Grass:");
            video.verifyClick("Anti-Aliasing:");
            video.verifyClick("Anti-Aliasing:");
            if (!AbstractModule.getModule("better_grass").isEnabled() || VideoProfile.Option.AA.get()!=1
                    || !AbstractModule.getModule("edge_smoothing").isEnabled()) throw new AssertionError("quality settings");
            if (dev.aether.fabric.graphics.AtlasAnisotropy.isSupported()) {
                video.verifyClick("Anisotropic Filtering:");
                if (!AbstractModule.getModule("texture_quality").isEnabled()) throw new AssertionError("AF");
            }
            video.keyTyped(' ',1);
        }
        if (tick==98) ((GuiAetherVideoSettings)mc.currentScreen).verifyClick("Resolution:");
        if (tick==107) {
            shot(mc,"modes");
            width=mc.displayWidth;
            ((GuiAetherVideoSettings)mc.currentScreen).verifyClick(VideoModes.size(VideoModes.available().get(0)));
        }
        if (tick==118) {
            if (width==mc.displayWidth) throw new AssertionError("resize");
            shot(mc,"confirm");
            ((GuiAetherVideoSettings)mc.currentScreen).verifyClick("Revert:");
        }
        if (tick==134) {
            if (width!=mc.displayWidth) throw new AssertionError("rollback");
            VideoProfile.load(mc.mcDataDir);
            if (!VideoProfile.configured || VideoProfile.Option.TREES.get()!=3) throw new AssertionError("persist");
            System.out.println("[Aether] setup checks passed");
            mc.shutdown();
        }
    }
}
