package dev.aether.fabric.graphics;

import java.util.*;

/** Face-local directions are left, down, right, up. Only connected edge pairs have a corner bit. */
public final class CtmRule {
    // Standard CTM tile numbers by edge mask, then by packed connected corners.
    private static final int[][] TILES = {
        {0},
        {3},
        {12},
        {5,15},
        {1},
        {2},
        {4,13},
        {7,29,31,14},
        {36},
        {17,39},
        {24},
        {19,43,41,27},
        {16,37},
        {18,40,42,38},
        {6,28,30,25},
        {46,21,9,22,8,34,23,45,20,10,35,44,11,32,33,26}
    };
    private static final int[] STRIP = {3, 2, 0, 1};
    public final String method;
    public final String[] paths;
    public final int faces;
    public final boolean exact;

    public CtmRule(Properties p, String file) {
        method = p.getProperty("method", "ctm").trim();
        int count;
        switch (method) {
            case "ctm": count = 47; break;
            case "horizontal": case "vertical": count = 4; break;
            case "fixed": case "top": count = 1; break;
            default: throw new IllegalArgumentException();
        }
        for (String key : new String[]{"biomes","heights","minHeight","maxHeight","metadata",
                "connectBlocks","connectTiles","name","renderPass","layer"})
            if (p.containsKey(key)) throw new IllegalArgumentException(key);
        if (Boolean.parseBoolean(p.getProperty("innerSeams"))) throw new IllegalArgumentException();
        String connect = p.getProperty("connect", "block").trim();
        if (!connect.equals("block") && !connect.equals("state")) throw new IllegalArgumentException();
        exact = connect.equals("state");
        int mask = 0;
        for (String f : p.getProperty("faces","all").trim().split("\\s+")) {
            switch (f) {
                case "all": mask = 63; break;
                case "sides": mask |= 60; break;
                case "down": case "bottom": mask |= 1; break;
                case "up": case "top": mask |= 2; break;
                case "north": mask |= 4; break;
                case "south": mask |= 8; break;
                case "west": mask |= 16; break;
                case "east": mask |= 32; break;
                default: throw new IllegalArgumentException();
            }
        }
        faces = mask;
        String dir = file.substring(0, file.lastIndexOf('/') + 1);
        List<String> names = new ArrayList<>();
        for (String name : p.getProperty("tiles","").trim().split("[,\\s]+")) {
            if (name.matches("[0-9]+-[0-9]+")) {
                String[] range = name.split("-");
                int first = Integer.parseInt(range[0]), last = Integer.parseInt(range[1]);
                if (last < first || last > 65535 || last - first >= count) throw new IllegalArgumentException();
                for (int i = first; i <= last; i++) names.add(dir + i);
            } else {
                if (name.endsWith(".png")) name = name.substring(0, name.length()-4);
                if (name.startsWith("./")) name = name.substring(2);
                if (name.contains("..") || !name.matches("[a-zA-Z0-9_-]+")) throw new IllegalArgumentException();
                names.add(dir + name);
            }
            if (names.size() > count) throw new IllegalArgumentException();
        }
        if (names.size() != count) throw new IllegalArgumentException();
        paths = names.toArray(new String[0]);
    }

    /** Safe shorthand for single full-cube vanilla sprites with a known owning block. */
    public static String sprite(String name) {
        String key = name.trim().replaceFirst("^(minecraft:)?(textures/)?(blocks/)?", "")
                .replaceFirst("\\.png$", "");
        if (!key.matches("[a-z0-9_]+")) throw new IllegalArgumentException("Unsupported tile");
        return key;
    }

    public static String owner(String sprite) {
        if (sprite.startsWith("glass_")) return "stained_glass";
        if (sprite.startsWith("wool_colored_")) return "wool";
        if (sprite.startsWith("planks_")) return "planks";
        return sprite;
    }

    public int select(int edges, int corners) {
        if ("fixed".equals(method)) return 0;
        if ("top".equals(method)) return (edges & 8) != 0 ? 0 : -1;
        if ("horizontal".equals(method)) return STRIP[(edges & 1) | ((edges >> 1) & 2)];
        if ("vertical".equals(method)) return STRIP[((edges >> 1) & 1) | ((edges >> 2) & 2)];
        int packed = 0, weight = 1;
        for (int i = 0; i < 4; i++) {
            int pair = (1 << i) | (1 << ((i+1) & 3));
            if ((edges & pair) != pair) continue;
            if ((corners & (1 << i)) != 0) packed |= weight;
            weight <<= 1;
        }
        return TILES[edges][packed];
    }
}
