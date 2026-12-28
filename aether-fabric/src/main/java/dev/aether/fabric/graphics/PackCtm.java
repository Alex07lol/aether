package dev.aether.fabric.graphics;

import dev.aether.fabric.mixin.PackFileAccessor;
import dev.aether.module.impl.graphics.PackCtmModule;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.resources.*;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.IBlockAccess;
import java.io.*;
import java.util.*;
import static net.minecraft.util.EnumFacing.*;

/** Only the reload thread builds the index. Mesh workers read the last complete snapshot. */
public final class PackCtm {
    private static final EnumFacing[][] DIR = {
        {WEST,NORTH,EAST,SOUTH}, {WEST,SOUTH,EAST,NORTH},
        {EAST,DOWN,WEST,UP}, {WEST,DOWN,EAST,UP},
        {NORTH,DOWN,SOUTH,UP}, {SOUTH,DOWN,NORTH,UP}
    };
    private static volatile Map<Block,PackCtm[]> index = Collections.emptyMap();
    private static final List<PackCtm> pending = new ArrayList<>();
    private final CtmRule rule;
    private final Block block;
    private final TextureAtlasSprite[] tiles;
    private final String match;
    private TextureAtlasSprite source;

    private PackCtm(CtmRule rule, Block block, TextureAtlasSprite[] tiles, String match) {
        this.match = match;
        this.rule = rule;
        this.block = block;
        this.tiles = tiles;
    }

    public static void register(TextureMap atlas, IResourceManager manager) {
        index = Collections.emptyMap();
        pending.clear();
        if (!PackCtmModule.active()) return;
        ResourcePackRepository repo = Minecraft.getMinecraft().getResourcePackRepository();
        if (repo == null) return;
        Set<String> files = new LinkedHashSet<>();
        List<ResourcePackRepository.Entry> packs = repo.getRepositoryEntries();
        for (int i = packs.size()-1; i >= 0 && files.size() < 128; i--) {
            IResourcePack pack = packs.get(i).getResourcePack();
            if (!(pack instanceof PackFileAccessor)) continue;
            Set<String> ordered = new TreeSet<>();
            try {
                CtmFiles.collect(((PackFileAccessor)pack).aether$packFile(), ordered);
                for (String path : ordered) {
                    if (files.size() >= 128) break;
                    files.add(path);
                }
            } catch (IOException | UncheckedIOException ignored) { }
        }
        int remaining = 256;
        for (String file : files) {
            try (InputStream in = manager.getResource(new ResourceLocation(file)).getInputStream()) {
                Properties p = CtmFiles.read(in);
                String match = null;
                if (p.containsKey("matchTiles")) {
                    match = CtmRule.sprite(p.getProperty("matchTiles"));
                    if (!p.containsKey("matchBlocks")) p.setProperty("matchBlocks", CtmRule.owner(match));
                    if ("tile".equals(p.getProperty("connect"))) p.setProperty("connect", "state");
                }
                if (!p.containsKey("matchBlocks")) continue;
                CtmRule rule = new CtmRule(p, file);
                if (rule.paths.length > remaining) continue;
                Set<Block> blocks = new LinkedHashSet<>();
                for (String name : p.getProperty("matchBlocks").trim().split("\\s+")) {
                    if (!name.matches("(minecraft:)?[a-z0-9_]+") || blocks.size() >= 32) continue;
                    Block b = Block.getBlockFromName(name);
                    if (b != null && Block.getIdFromBlock(b) > 0) blocks.add(b);
                }
                if (blocks.isEmpty()) continue;
                if (!CtmFiles.complete(rule, path -> manager.getResource(new ResourceLocation(path)).getInputStream()))
                    continue;
                TextureAtlasSprite[] sprites = new TextureAtlasSprite[rule.paths.length];
                for (int i = 0; i < sprites.length; i++)
                    sprites[i] = atlas.registerSprite(new ResourceLocation("aether_ctm/" + rule.paths[i]));
                remaining -= sprites.length;
                for (Block b : blocks) pending.add(new PackCtm(rule,b,sprites,match));
            } catch (IOException | IllegalArgumentException ignored) { }
        }
    }

    public static void publish(TextureMap atlas) {
        if (pending.isEmpty()) return;
        Map<Block,List<PackCtm>> grouped = new IdentityHashMap<>();
        rules: for (PackCtm entry : pending) {
            for (TextureAtlasSprite sprite : entry.tiles)
                if (atlas.getAtlasSprite(sprite.getIconName()) != sprite) continue rules;
            if (entry.match != null) {
                String key = "minecraft:blocks/" + entry.match;
                entry.source = atlas.getAtlasSprite(key);
                if (!key.equals(entry.source.getIconName())) continue;
            }
            grouped.computeIfAbsent(entry.block, b -> new ArrayList<>()).add(entry);
        }
        Map<Block,PackCtm[]> ready = new IdentityHashMap<>();
        for (Map.Entry<Block,List<PackCtm>> e : grouped.entrySet())
            ready.put(e.getKey(), e.getValue().toArray(new PackCtm[0]));
        pending.clear();
        index = ready;
    }

    public static int[] apply(Block block, IBlockAccess world, BlockPos pos, int[] data) {
        if (!PackCtmModule.active()) return data;
        PackCtm[] rules = index.get(block);
        if (rules == null || world == null || pos == null) return data;
        int axes = GlassEdges.axes(data);
        if (axes == 0) return data;
        int normal = Integer.numberOfTrailingZeros(7 ^ axes);
        int face = (normal == 1 ? 0 : normal == 2 ? 2 : 4) + (Float.intBitsToFloat(data[normal]) == 1 ? 1 : 0);
        for (PackCtm entry : rules) {
            if ((entry.rule.faces & (1 << face)) == 0) continue;
            TextureAtlasSprite source = entry.source;
            if (source != null && !CtmUv.inside(data, source.getMinU(), source.getMaxU(), source.getMinV(), source.getMaxV()))
                continue;
            int tile = entry.choose(world, pos, face);
            if (tile < 0) continue;
            TextureAtlasSprite s = entry.tiles[tile];
            return CtmUv.map(data, s.getMinU(), s.getMaxU(), s.getMinV(), s.getMaxV());
        }
        return data;
    }

    private boolean joins(IBlockState own, IBlockState other) {
        return own == other || (source == null && !rule.exact && other.getBlock() == block && block != net.minecraft.init.Blocks.stained_glass);
    }

    private int choose(IBlockAccess world, BlockPos pos, int face) {
        if (!rule.acceptsHeight(pos.getY())) return -1;
        if (rule.checksMetadata() && !rule.acceptsMeta(block.getMetaFromState(world.getBlockState(pos)))) return -1;
        if (rule.checksBiome() && !rule.acceptsBiome(world.getBiomeGenForCoords(pos).biomeName)) return -1;
        if ("repeat".equals(rule.method) || "random".equals(rule.method))
            return rule.at(pos.getX(),pos.getY(),pos.getZ(),face);
        if ("fixed".equals(rule.method)) return 0;
        if ("top".equals(rule.method) && face < 2) return -1;
        EnumFacing[] dirs = DIR[face];
        IBlockState own = world.getBlockState(pos);
        int edges = 0, corners = 0;
        int needed = "horizontal".equals(rule.method) ? 5 : "vertical".equals(rule.method) ? 10
                : "top".equals(rule.method) ? 8 : 15;
        for (int i = 0; i < 4; i++)
            if ((needed & (1 << i)) != 0 && joins(own,world.getBlockState(pos.offset(dirs[i])))) edges |= 1 << i;
        if ("ctm".equals(rule.method)) {
            for (int i = 0; i < 4; i++) {
                int next = (i+1) & 3;
                int pair = (1 << i) | (1 << next);
                if ((edges & pair) == pair && joins(own,world.getBlockState(pos.offset(dirs[i]).offset(dirs[next]))))
                    corners |= 1 << i;
            }
        }
        return rule.select(edges, corners);
    }
}
