package dev.aether.fabric.graphics;

import java.util.Properties;

public final class CtmRuleTest {
    private static CtmRule rule(String method, String tiles) {
        Properties p = new Properties();
        p.setProperty("method", method);
        p.setProperty("tiles", tiles);
        return new CtmRule(p, "optifine/ctm/glass/glass.properties");
    }

    public static void main(String[] args) {
        CtmRule c = rule("ctm", "0-46");
        boolean[] seen = new boolean[47];
        for (int mask = 0; mask < 16; mask++) for (int corners = 0; corners < 16; corners++) {
            int tile = c.select(mask,corners);
            seen[tile] = true;
            int allowed = mask & ((mask >> 1) | ((mask & 1) << 3));
            if (tile != c.select(mask, corners & allowed)) throw new AssertionError("unconnected corner");
        }
        for (boolean hit : seen) if (!hit) throw new AssertionError("unreachable tile");
        if (c.select(15,15) != 26 || c.select(15,0) != 46 || c.select(0,15) != 0
                || c.select(6,2) != 13 || c.select(9,8) != 39) throw new AssertionError("layout");
        if (rule("horizontal","0-3").select(5,0) != 1 || rule("vertical","0-3").select(8,0) != 0
                || rule("top","./side.png").select(0,0) != -1
                || !rule("fixed","a.png").paths[0].equals("optifine/ctm/glass/a")) throw new AssertionError("strip");
        Properties props = new Properties();
        props.setProperty("method","repeat");
        props.setProperty("width","3");
        props.setProperty("height","2");
        props.setProperty("tiles","0-5");
        props.setProperty("metadata","0 2-4");
        props.setProperty("heights","0-32 100-128");
        props.setProperty("biomes","!DeepOcean Ice_Plains");
        CtmRule repeated = new CtmRule(props,"test.properties");
        for (int face=0; face<6; face++) {
            int tile = repeated.at(-5,-3,-7,face);
            if (tile < 0 || tile >= 6 || repeated.at(1,3,-1,face) != tile)
                throw new AssertionError("negative pattern coordinates");
        }
        if (!repeated.acceptsHeight(100) || repeated.acceptsHeight(33) || !repeated.acceptsMeta(3)
                || repeated.acceptsMeta(1) || repeated.acceptsBiome("Deep Ocean")
                || repeated.acceptsBiome("Ice Plains") || !repeated.acceptsBiome("Forest"))
            throw new AssertionError("predicates");
        props.clear();
        props.setProperty("method","random");
        props.setProperty("tiles","0-2");
        props.setProperty("weights","1 0 4");
        props.setProperty("symmetry","opposite");
        CtmRule random = new CtmRule(props,"test.properties");
        int heavy = 0;
        for (int x=-500; x<500; x++) {
            int tile = random.at(x,32,17,4);
            if (tile == 1 || tile != random.at(x,32,17,5)) throw new AssertionError("weighted symmetry");
            if (tile == 2) heavy++;
        }
        if (heavy < 700 || heavy > 900) throw new AssertionError("distribution");
        if (rule("horizontal+vertical","0-6").select(10,0) != 5
                || rule("vertical+horizontal","0-6").select(5,0) != 5) throw new AssertionError("strips");
        for (String invalid : new String[]{"../a", "0-2147483647", "0-45", "0-47"}) {
            try { rule("ctm",invalid); throw new AssertionError("invalid range"); }
            catch (IllegalArgumentException expected) {}
        }
    }
}
