package dev.aether.fabric.ui;

import java.awt.Color;
import java.awt.Font;
import java.io.*;
import java.nio.file.*;
import java.util.Properties;

/** Local preferences. A portable theme never selects media on somebody else's disk. */
final class Appearance implements Cloneable {
    // All fields are primitives or immutable strings. A preview never mutates the active theme.
    Appearance copy() {
        try { return (Appearance) super.clone(); }
        catch (CloneNotSupportedException impossible) { throw new AssertionError(impossible); }
    }

    static Appearance current = new Appearance();
    static int revision;
    static Path root;
    String background = "", accent = "", surface = "", family = "Default", palette = "";
    int opacity = 96, radius = 7, size = 100, shadow = 20, blur, quality = 2, density = 1, duration = 120;
    int spread=1, softness=3;
    enum Intro { ASSEMBLE, REVEAL, STATIC, OFF }
    Intro intro = Intro.ASSEMBLE;
    String startupPalette = "";
    int startupFps = 60;
    boolean startupDetails = true;
    boolean bold, minimal, clock = true, ease = true;

    static void init(File game) {
        if (root != null) return;
        root = game.toPath().resolve("aether");
        try { apply(read(root.resolve("appearance.properties"), true)); }
        catch (IOException | IllegalArgumentException ignored) { }
    }

    static void apply(Appearance a) {
        current = a;
        revision++;
        if (!a.palette.isEmpty()) AetherTheme.set(AetherTheme.fromLabel(a.palette));
        AetherTheme.override(a);
        StudioArt.refreshFonts();
    }

    Font font(Font original) {
        Font base = family.equals("Default") ? original : new Font(family, Font.PLAIN, 12);
        return base.deriveFont(bold ? Font.BOLD : original.getStyle(), original.getSize2D()*size/100f);
    }

    static String color(String s) {
        String v = s.trim().replace("#","");
        if (v.isEmpty()) return "";
        if (v.matches("[0-9a-fA-F]{6}")) return v.toUpperCase(java.util.Locale.ROOT);
        boolean hsv = v.startsWith("hsv ");
        String[] parts = v.replaceFirst("^(rgb|hsv) ", "").split(",");
        if (parts.length != 3) throw new IllegalArgumentException();
        int a = Integer.parseInt(parts[0].trim()), b = Integer.parseInt(parts[1].trim()), c = Integer.parseInt(parts[2].trim());
        if (hsv && (a<0 || a>360 || b<0 || b>100 || c<0 || c>100)) throw new IllegalArgumentException();
        int rgb = hsv ? Color.HSBtoRGB(a/360f,b/100f,c/100f) : new Color(a,b,c).getRGB();
        return String.format("%06X", rgb & 0xffffff);
    }

    private static int num(Properties p, String k, int fallback, int min, int max) {
        return Math.max(min, Math.min(max, Integer.parseInt(p.getProperty(k, ""+fallback))));
    }

    static Appearance read(Path path, boolean local) throws IOException {
        if (Files.size(path)>32768) throw new IOException();
        Properties p = new Properties();
        try (InputStream in = Files.newInputStream(path)) { p.load(in); }
        Appearance a = new Appearance();
        a.background = local ? p.getProperty("background","") : current.background;
        a.palette = p.getProperty("palette","");
        a.startupPalette = p.getProperty("startupPalette","");
        try { a.intro = Intro.valueOf(p.getProperty("intro", "ASSEMBLE")); }
        catch (IllegalArgumentException ignored) { a.intro = Intro.ASSEMBLE; }
        a.startupFps = "30".equals(p.getProperty("startupFps")) ? 30 : 60;
        a.startupDetails = Boolean.parseBoolean(p.getProperty("startupDetails","true"));
        a.accent = color(p.getProperty("accent",""));
        a.surface = color(p.getProperty("surface",""));
        a.family = p.getProperty("family","Default");
        a.opacity = num(p,"opacity",96,40,100);
        a.radius = num(p,"radius",7,0,16);
        a.size = num(p,"size",100,85,110);
        a.spread=num(p,"spread",1,0,6);
        a.softness=num(p,"softness",3,0,8);
        a.shadow = num(p,"shadow",20,0,80);
        a.blur = num(p,"blur",0,0,20);
        a.quality = num(p,"quality",2,1,3);
        a.density = num(p,"density",1,0,2);
        a.duration = num(p,"duration",120,0,300);
        a.bold = Boolean.parseBoolean(p.getProperty("bold","false"));
        a.minimal = Boolean.parseBoolean(p.getProperty("minimal","false"));
        a.clock = Boolean.parseBoolean(p.getProperty("clock","true"));
        a.ease = Boolean.parseBoolean(p.getProperty("ease","true"));
        return a;
    }

    void save(boolean local) throws IOException {
        Files.createDirectories(root);
        Properties p = new Properties();
        if (local) p.setProperty("background",background);
        p.setProperty("palette",palette.isEmpty() ? AetherTheme.current().label : palette);
        p.setProperty("intro",intro.name());
        p.setProperty("startupPalette",startupPalette);
        p.setProperty("startupFps",Integer.toString(startupFps));
        p.setProperty("startupDetails",Boolean.toString(startupDetails));
        p.setProperty("family",family);
        p.setProperty("accent",accent);
        p.setProperty("surface",surface);
        String[] keys={"spread","softness","opacity","radius","size","shadow","blur","quality","density","duration","bold","minimal","clock","ease"};
        Object[] values={spread,softness,opacity,radius,size,shadow,blur,quality,density,duration,bold,minimal,clock,ease};
        for(int i=0;i<keys.length;i++) p.setProperty(keys[i],values[i].toString());
        Path tmp = Files.createTempFile(root,"appearance",".tmp");
        try {
            try(OutputStream out=Files.newOutputStream(tmp)){p.store(out,"Aether appearance");}
            Files.move(tmp,root.resolve(local?"appearance.properties":"theme.properties"),StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
    }
}
