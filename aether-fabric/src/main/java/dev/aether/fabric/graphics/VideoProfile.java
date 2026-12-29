package dev.aether.fabric.graphics;

import dev.aether.fabric.config.FabricModuleConfig;
import dev.aether.module.AbstractModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.settings.GameSettings;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** Separate from per-server module profiles. Render workers only read published values. */
public final class VideoProfile {
    public enum Option {
        AA(0,1), TREES(0,3), WEATHER(0,3), WATER(0,1), ITEMS(0,1), TRANSLUCENT(0,1),
        FOG(3,3), VIGNETTE(0,3), BLEND(1,3), HEIGHT(0,128), DISTANCE(100,500), SCALE(100,100);
        public final int initial, max;
        private volatile int value;
        Option(int initial, int max) { this.value = this.initial = initial; this.max = max; }
        public int get() { return value; }
        public void set(int n) {
            int min = this == SCALE || this == DISTANCE ? 25 : this == HEIGHT ? -64 : 0;
            value = Math.max(min, Math.min(max, n));
        }
    }
    public enum Preset {
        MAX("Maximum FPS", false,0,1,1,2,0,0,75,65),
        COMPETITIVE("Competitive",false,0,2,2,1,1,0,100,100),
        BALANCED("Balanced",true,1,2,2,1,1,1,100,100),
        QUALITY("Quality",true,2,3,3,0,2,2,100,150);
        public final String title;
        final boolean fancy;
        final int clouds, trees, weather, particles, ao, blend, scale, distance;
        Preset(String title, boolean fancy, int clouds, int trees, int weather, int particles,
               int ao, int blend, int scale, int distance) {
            this.title=title; this.fancy=fancy; this.clouds=clouds; this.trees=trees;
            this.weather=weather; this.particles=particles; this.ao=ao; this.blend=blend;
            this.scale=scale; this.distance=distance;
        }
        public void apply(Minecraft mc) {
            GameSettings g = mc.gameSettings;
            g.fancyGraphics=fancy; g.clouds=clouds; g.ambientOcclusion=ao;
            if (clouds==2) cloudWalls();
            g.particleSetting=particles; g.entityShadows=fancy;
            Option.TREES.set(trees); Option.WEATHER.set(weather);
            Option.BLEND.set(blend); Option.DISTANCE.set(distance); Option.SCALE.set(scale);
            Option.FOG.set(fancy ? 2 : 1); Option.VIGNETTE.set(fancy ? 3 : 1);
            Option.WATER.set(fancy ? 0 : 1); Option.ITEMS.set(fancy ? 0 : 1);
            Option.TRANSLUCENT.set(this == MAX ? 1 : 0);
            for (String id : new String[]{"fast_clouds","fast_weather","entity_culling","particle_cull",
                    "item_model_cache","smart_animations","render_regions","chunk_budget"}) enable(id,true);
            Option.AA.set(this==QUALITY ? 1 : 0);
            enable("edge_smoothing", this == QUALITY && EdgeSmoothingRenderer.isSupported());
            choice("dynamic_lights",this == QUALITY ? "Fancy" : "Off");
            choice("better_grass", this == QUALITY ? "Fancy" : "Off");
            g.saveOptions();
            FabricModuleConfig.changed();
            save();
            if (mc.theWorld != null) mc.renderGlobal.loadRenderers();
        }
    }
    private static Path file;
    public static boolean configured;
    private VideoProfile() {}
    public static void cloudWalls() {
        AbstractModule clouds=AbstractModule.getModule("fast_clouds");
        if (clouds!=null) {
            clouds.setBoolValue("simple",false);
            FabricModuleConfig.changed();
        }
    }
    private static void choice(String id, String mode) {
        AbstractModule module=AbstractModule.getModule(id);
        if (module != null) module.setStringValue("mode", mode);
        enable(id, !"Off".equals(mode));
    }
    public static void enable(String id, boolean on) {
        AbstractModule module=AbstractModule.getModule(id);
        if (module != null && module.isEnabled()!=on) {
            if (on) module.enable(); else module.disable();
        }
    }
    public static void load(File dir) {
        file=dir.toPath().resolve("config/aether-video.properties");
        Properties p=new Properties();
        if (Files.isRegularFile(file)) try (InputStream in=Files.newInputStream(file)) {
            p.load(in);
        } catch (IOException | IllegalArgumentException e) { System.err.println("[Aether] Video settings: "+e); }
        configured=Boolean.parseBoolean(p.getProperty("setup"));
        for (Option o:Option.values()) {
            try { o.set(Integer.parseInt(p.getProperty(o.name(),String.valueOf(o.initial)))); }
            catch (NumberFormatException e) { o.set(o.initial); }
        }
    }
    public static void save() {
        if (file==null) return;
        Properties p=new Properties();
        p.setProperty("setup",String.valueOf(configured));
        for (Option o:Option.values()) p.setProperty(o.name(),String.valueOf(o.get()));
        try {
            Files.createDirectories(file.getParent());
            Path tmp=file.resolveSibling("aether-video.tmp");
            try (OutputStream out=Files.newOutputStream(tmp)) { p.store(out,"Aether Video"); }
            Files.move(tmp,file,StandardCopyOption.REPLACE_EXISTING);
        } catch(IOException e) { System.err.println("[Aether] Could not save video settings: "+e); }
    }
    public static boolean fancyRain(boolean global) {
        return Option.WEATHER.get()==0 ? global : Option.WEATHER.get()==3;
    }
    public static int scale(int adaptive,int w,int h) {
        return Math.min(Option.SCALE.get(), dev.aether.fabric.performance.WorldScale.safePercent(w,h,adaptive));
    }
}
