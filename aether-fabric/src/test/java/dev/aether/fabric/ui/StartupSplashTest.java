package dev.aether.fabric.ui;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;

public final class StartupSplashTest {
    public static void main(String[] args) throws Exception {
        Path game=Files.createTempDirectory("aether-boot");
        Path oldRoot=Appearance.root;
        Appearance.root=game.resolve("aether");
        Path file=Appearance.root.resolve("appearance.properties");
        try {
            Appearance a=StartupSplash.settings(game);
            if(a.intro!=Appearance.Intro.ASSEMBLE || a.startupFps!=60) throw new AssertionError("Defaults");
            a.palette="Midnight";
            a.accent="11EE99";
            a.startupDetails=false;
            a.startupFps=30;
            a.save(true);
            Appearance saved=StartupSplash.settings(game);
            if(saved.startupDetails || saved.startupFps!=30) throw new AssertionError("Preferences");
            if(progressColor(saved)!=0x11ee99) throw new AssertionError("Follow client");
            saved.startupPalette="Forest";
            saved.intro=Appearance.Intro.STATIC;
            saved.save(true);
            if(progressColor(StartupSplash.settings(game))!=(AetherTheme.FOREST.defaultAccent()&0xffffff))
                throw new AssertionError("Splash palette");
            saved.intro=Appearance.Intro.OFF;
            saved.save(true);
            if(StartupSplash.settings(game).intro!=Appearance.Intro.OFF) throw new AssertionError("Disabled");
            Files.write(file,Collections.singletonList("accent=invalid"));
            if(!StartupSplash.settings(game).accent.isEmpty()) throw new AssertionError("Malformed preferences");
            double last=0;
            for(StartupSplash.Stage stage:StartupSplash.Stage.values()) {
                if(stage.fraction<=last || stage.fraction>1) throw new AssertionError("Stage order");
                last=stage.fraction;
            }
            System.out.println("StartupSplashTest passed");
        } finally {
            Appearance.root=oldRoot;
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
            Files.deleteIfExists(game);
        }
    }

    private static int progressColor(Appearance a) {
        StartupArt art=new StartupArt(a);
        BufferedImage frame=new BufferedImage(640,360,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=frame.createGraphics();
        try {
            for(double t:new double[]{0,.4,1.1,2}) art.paint(g,t,1,"Ready");
        } finally { g.dispose(); }
        return frame.getRGB(502,293)&0xffffff;
    }
}
