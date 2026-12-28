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
    private final int width, height, symmetry;
    private final int[] weights;
    private final BitSet levels, variants;
    private final Set<String> biomes = new HashSet<>();
    private final boolean excludeBiomes;

    private static BitSet ranges(String spec, int max) {
        if (spec == null) return null;
        BitSet bits = new BitSet(max+1);
        for (String token : spec.trim().split("[,\\s]+")) {
            if (!token.matches("[0-9]+(-[0-9]+)?")) throw new IllegalArgumentException("range");
            String[] pair = token.split("-");
            int from = Integer.parseInt(pair[0]), to = Integer.parseInt(pair[pair.length-1]);
            if (from > to || to > max) throw new IllegalArgumentException("range");
            bits.set(from,to+1);
        }
        return bits;
    }

    public boolean acceptsHeight(int y) { return levels == null || (y >= 0 && levels.get(y)); }
    public boolean checksMetadata() { return variants != null; }
    public boolean acceptsMeta(int m) { return variants == null || (m >= 0 && variants.get(m)); }
    public boolean checksBiome() { return !biomes.isEmpty(); }
    public boolean acceptsBiome(String name) {
        return biomes.isEmpty() || (biomes.contains(biomeKey(name)) != excludeBiomes);
    }
    private static String biomeKey(String name) {
        return name.toLowerCase(Locale.ROOT).replace("minecraft:","").replace("_","").replace(" ","");
    }

    public CtmRule(Properties p, String file) {
        method = p.getProperty("method", "ctm").trim();
        width = Integer.parseInt(p.getProperty("width","1").trim());
        height = Integer.parseInt(p.getProperty("height","1").trim());
        if (width < 1 || width > 64 || height < 1 || height > 64 || width * height > 256)
            throw new IllegalArgumentException("pattern size");
        String sym = p.getProperty("symmetry","none").trim();
        symmetry = "all".equals(sym) ? 2 : "opposite".equals(sym) ? 1 : 0;
        variants = ranges(p.getProperty("metadata"),15);
        String levelsSpec = p.getProperty("heights");
        if (levelsSpec == null && (p.containsKey("minHeight") || p.containsKey("maxHeight")))
            levelsSpec = p.getProperty("minHeight","0").trim() + "-" + p.getProperty("maxHeight","255").trim();
        levels = ranges(levelsSpec,255);
        String namesSpec = p.getProperty("biomes","").trim();
        excludeBiomes = namesSpec.startsWith("!");
        if (excludeBiomes) namesSpec = namesSpec.substring(1).trim();
        if (!namesSpec.isEmpty())
            for (String name : namesSpec.split("\\s+")) biomes.add(biomeKey(name));
        int count;
        switch (method) {
            case "horizontal+vertical": case "vertical+horizontal": count = 7; break;
            case "random": count = 256; break;
            case "repeat": count = width * height; break;
            case "ctm": count = 47; break;
            case "horizontal": case "vertical": count = 4; break;
            case "fixed": case "top": count = 1; break;
            default: throw new IllegalArgumentException();
        }
        for (String key : new String[]{"linked","randomLoops",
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
        if ("random".equals(method)) {
            count = names.size();
            String[] values = p.containsKey("weights") ? p.getProperty("weights").trim().split("\\s+") : null;
            if (count == 0 || (values != null && values.length != count)) throw new IllegalArgumentException("weights");
            weights = new int[count];
            int total = 0;
            for (int i=0; i<count; i++) {
                int weight = values == null ? 1 : Integer.parseInt(values[i]);
                if (weight < 0 || weight > 1000000) throw new IllegalArgumentException("weight");
                weights[i] = total += weight;
            }
            if (total == 0) throw new IllegalArgumentException("empty distribution");
        } else {
            if (names.size() != count) throw new IllegalArgumentException();
            weights = null;
        }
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

    public int at(int x, int y, int z, int face) {
        int side = symmetry == 2 ? 0 : symmetry == 1 ? face & ~1 : face;
        if (weights != null) {
            long seed = 3129871L * x ^ 116129781L * z ^ y;
            seed = seed * seed * 42317861L + seed * 11L + side * 1013904223L;
            seed ^= seed >>> 16;
            int pick = Math.floorMod((int)(seed ^ (seed >>> 32)),weights[weights.length-1]);
            int lo=0, hi=weights.length-1;
            while (lo<hi) {
                int mid=(lo+hi)>>>1;
                if (pick < weights[mid]) hi=mid; else lo=mid+1;
            }
            return lo;
        }
        int u = side == 2 ? -x-1 : side == 4 ? z : side == 5 ? -z-1 : x;
        int v = side == 0 ? -z-1 : side == 1 ? z : -y-1;
        return Math.floorMod(u,width) + width*Math.floorMod(v,height);
    }

    public int select(int edges, int corners) {
        if ("fixed".equals(method)) return 0;
        if ("top".equals(method)) return (edges & 8) != 0 ? 0 : -1;
        int h = STRIP[(edges & 1) | ((edges >> 1) & 2)];
        int v = STRIP[((edges >> 1) & 1) | ((edges >> 2) & 2)];
        if ("horizontal".equals(method)) return h;
        if ("vertical".equals(method)) return v;
        if ("horizontal+vertical".equals(method)) return h == 3 && v != 3 ? 4 + v : h;
        if ("vertical+horizontal".equals(method)) return v == 3 && h != 3 ? 4 + h : v;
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
