package dev.aether.fabric.ui;

import java.nio.file.*;

public final class AppearanceTest {
    public static void main(String[] args) throws Exception {
        if(!"FF0000".equals(Appearance.color("hsv 0,100,100"))
            || !"00FF00".equals(Appearance.color("rgb 0,255,0"))
            || !"ABCDE0".equals(Appearance.color("#abcde0"))) throw new AssertionError("Colors");
        Path dir=Files.createTempDirectory("appearance");
        try {
            Appearance.root=dir;
            Appearance a=new Appearance();
            a.background="/private/local.mov";
            a.radius=4;
            a.accent="112233";
            Appearance draft=a.copy();
            draft.palette="Forest";
            draft.radius=16;
            draft.accent="ABCDEF";
            int original=AetherTheme.FOREST.modsAccent;
            if(a.radius!=4 || !"112233".equals(a.accent) || !a.palette.isEmpty()
                    || AetherTheme.FOREST.highlight(draft)!=0xffabcdef
                    || AetherTheme.FOREST.modsAccent!=original) throw new AssertionError("Draft isolation");
            draft.save(false);
            Appearance pending=Appearance.read(dir.resolve("theme.properties"),false);
            if(!"Forest".equals(pending.palette) || pending.radius!=16 || !pending.background.isEmpty()
                    || Files.exists(dir.resolve("appearance.properties"))) throw new AssertionError("Draft export");
            a.save(false);
            a.save(true);
            Appearance exported=Appearance.read(dir.resolve("theme.properties"),false);
            Appearance restored=Appearance.read(dir.resolve("appearance.properties"),true);
            if(!exported.background.isEmpty() || exported.radius!=4 || !"112233".equals(exported.accent)
                    || !restored.background.equals(a.background)) throw new AssertionError("Round trip");
            System.out.println("AppearanceTest passed");
        } finally {
            Files.deleteIfExists(dir.resolve("theme.properties"));
            Files.deleteIfExists(dir.resolve("appearance.properties"));
            Files.deleteIfExists(dir);
        }
    }
}
