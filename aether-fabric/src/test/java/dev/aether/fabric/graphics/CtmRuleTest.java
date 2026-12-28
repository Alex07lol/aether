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
        for (String invalid : new String[]{"../a", "0-2147483647", "0-45", "0-47"}) {
            try { rule("ctm",invalid); throw new AssertionError("invalid range"); }
            catch (IllegalArgumentException expected) {}
        }
    }
}
