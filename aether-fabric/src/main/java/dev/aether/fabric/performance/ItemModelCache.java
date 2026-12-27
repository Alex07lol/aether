package dev.aether.fabric.performance;

import dev.aether.module.AbstractModule;
import dev.aether.module.impl.performance.ItemModelCacheModule;
import net.minecraft.client.renderer.ItemMeshDefinition;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.resources.model.IBakedModel;
import net.minecraft.item.Item;

import java.util.IdentityHashMap;
import java.util.Map;

/**
 * Remembers baked item models for {@link ItemModelCacheModule}.
 * <p>
 * Each item keeps up to eight answers, found by a short scan of the damage values. Answers are
 * kept only when the item has no model rule, or a rule from vanilla's {@code RenderItem}; an item
 * whose rule comes from another mod is left to vanilla every time. Any change to the model table
 * starts a new generation, which drops every kept answer.
 */
public final class ItemModelCache {

    private static final int SIZE = 8;
    private static final Map<Item, Entry> CACHE = new IdentityHashMap<Item, Entry>();
    private static AbstractModule cachedModule;
    private static int generation = 1;

    private static final class Entry {
        int generation;
        /** 0 not checked yet, 1 vanilla rule or no rule (kept), 2 a rule from another mod. */
        byte rule;
        int count;
        int next;
        final int[] metas = new int[SIZE];
        final IBakedModel[] models = new IBakedModel[SIZE];
    }

    private ItemModelCache() {
    }

    public static boolean enabled() {
        AbstractModule module = cachedModule;
        if (module == null) {
            module = AbstractModule.getModule(ItemModelCacheModule.ID);
            cachedModule = module;
        }
        return module != null && module.isEnabled();
    }

    /** The model table changed: drop every kept answer. */
    public static synchronized void invalidate() {
        generation++;
        CACHE.clear();
    }

    /** The kept model for this item and damage value, or null. */
    public static synchronized IBakedModel find(Item item, int meta) {
        Entry entry = CACHE.get(item);
        if (entry == null || entry.generation != generation) {
            return null;
        }
        for (int i = 0; i < entry.count; i++) {
            if (entry.metas[i] == meta) {
                return entry.models[i];
            }
        }
        return null;
    }

    /** Keeps vanilla's answer for this item and damage value, if the model rule is vanilla's. */
    public static synchronized void store(Item item, int meta, IBakedModel model,
                                         Map<Item, ItemMeshDefinition> shapers) {
        if (model == null) {
            return;
        }
        Entry entry = CACHE.get(item);
        if (entry == null) {
            entry = new Entry();
            CACHE.put(item, entry);
        }
        if (entry.generation != generation) {
            entry.generation = generation;
            entry.count = 0;
            entry.next = 0;
            entry.rule = 0;
        }
        if (entry.rule == 0) {
            ItemMeshDefinition rule = shapers == null ? null : shapers.get(item);
            entry.rule = (byte) (rule == null || rule.getClass().getEnclosingClass() == RenderItem.class ? 1 : 2);
        }
        if (entry.rule != 1) {
            return;
        }
        int slot = entry.count < SIZE ? entry.count++ : entry.next++ & (SIZE - 1);
        entry.metas[slot] = meta;
        entry.models[slot] = model;
    }
}
