package dev.aether.fabric.graphics;

import java.util.Properties;

public final class SkyLayerTest {
    public static void main(String[] args) {
        Properties p = new Properties();
        p.setProperty("startFadeIn", "18:00");
        p.setProperty("endFadeIn", "19:00");
        p.setProperty("endFadeOut", "06:00");
        p.setProperty("source", "./dusk.png");
        SkyLayer l = new SkyLayer(p, "optifine", 1);
        if (!l.path.equals("optifine/sky/world0/dusk.png") || l.opacity(12500,0,0) != .5F
                || l.opacity(23500,0,0) != .5F || l.opacity(6000,0,0) != 0
                || l.opacity(-6000,0,0) != 1 || l.opacity(18000,1,0) != 0)
            throw new AssertionError("fade");
        p.clear();
        p.setProperty("weather", "rain thunder");
        l = new SkyLayer(p, "mcpatcher", 2);
        if (l.opacity(0,.75F,.5F) != .75F || !l.path.equals("mcpatcher/sky/world0/sky2.png"))
            throw new AssertionError("weather");
        for (String invalid : new String[]{"../bad.png", "file:test.png", "x.jpg"}) {
            p.setProperty("source", invalid);
            try { new SkyLayer(p,"optifine",1); throw new AssertionError("path"); }
            catch (IllegalArgumentException expected) { }
        }
    }
}
