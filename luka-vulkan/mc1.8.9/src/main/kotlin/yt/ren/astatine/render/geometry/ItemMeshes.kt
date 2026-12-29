package yt.ren.astatine.render.geometry

import net.minecraft.client.render.model.block.BakedModel
import net.minecraft.client.render.vertex.BufferBuilder
import net.minecraft.item.ItemStack
import net.minecraft.util.math.Direction
import yt.ren.astatine.render.GL
import java.util.IdentityHashMap

/**
 * Item models as permanent GPU meshes, so a held item is drawn by reference instead of copying its vertices every frame.
 * One mesh per (model, colour). Game thread only.
 */
object ItemMeshes {
    /** ASTATINE_ITEM_MESHES=off goes back to drawing items as immediate geometry, for comparisons. */
    @JvmField
    val ENABLED: Boolean = System.getenv("ASTATINE_ITEM_MESHES") != "off"

    const val NONE = 0L

    private const val PLAIN = 0x7FFFFFFE00000000L

    private const val MAX_MESHES = 2048

    // Common GUI items alternate between a base mesh and a glint mesh. Keep both
    // keys unboxed and only allocate a map for models with more colour variants.
    private class Entry(val model: BakedModel, val tinted: Boolean) {
        var firstKey = 0L
        var first = NONE
        var secondKey = 0L
        var second = NONE
        var variants: MutableMap<Long, Long>? = null

        fun find(key: Long): Long = when {
            first != NONE && key == firstKey -> first
            second != NONE && key == secondKey -> second
            else -> variants?.get(key) ?: NONE
        }

        fun release() {
            if (first != NONE) GL.releaseMesh(first)
            if (second != NONE) GL.releaseMesh(second)
            variants?.values?.forEach { GL.releaseMesh(it) }
        }
    }

    // Evict one cold model at capacity instead of rebuilding every cached model.
    private val recent = java.util.LinkedHashMap<Entry, Unit>(256, 0.75f, true)

    private val entries = IdentityHashMap<BakedModel, Entry>()
    private var count = 0

    @JvmField
    val builder = BufferBuilder(1 shl 18)

    private fun entry(model: BakedModel): Entry = entries.getOrPut(model) {
        val tinted = Direction.entries.any { face -> model.getQuads(face).any { it.hasTint() } } || model.quads.any { it.hasTint() }
        Entry(model, tinted)
    }

    /**
     * What makes this draw's vertices different from another draw of the same model. Generated item models mark every
     * layer as tinted even when the item has no colour, so the colours are asked for instead of assumed.
     */
    @JvmStatic
    fun key(model: BakedModel, color: Int, stack: ItemStack?): Long {
        if (color != -1 || stack == null || !entry(model).tinted) return PLAIN or (color.toLong() and 0xFFFFFFFFL)
        val item = stack.item
        return (item.getColorTint(stack, 0).toLong() shl 32) or (item.getColorTint(stack, 1).toLong() and 0xFFFFFFFFL)
    }

    /** The mesh for this model and key, or [NONE] if it has not been built. */
    @JvmStatic
    fun find(model: BakedModel, key: Long): Long {
        val e = entry(model)
        val mesh = e.find(key)
        if (mesh != NONE) recent[e]
        return mesh
    }

    @JvmStatic
    fun store(model: BakedModel, key: Long, mesh: Long) {
        if (mesh == NONE) return
        if (count >= MAX_MESHES) {
            val cold = recent.keys.iterator().next()
            recent.remove(cold)
            entries.remove(cold.model)
            count -= 1 + (if (cold.second != NONE) 1 else 0) + (cold.variants?.size ?: 0)
            cold.release()
        }
        val e = entry(model)
        when {
            e.first == NONE -> { e.firstKey = key; e.first = mesh }
            e.second == NONE -> { e.secondKey = key; e.second = mesh }
            else -> {
                val variants = e.variants ?: HashMap<Long, Long>().also { e.variants = it }
                variants[key] = mesh
            }
        }
        recent[e] = Unit
        count++
    }

    /** Models are rebuilt on a resource reload, so the old meshes can never be reached again. */
    @JvmStatic
    fun clear() {
        for (entry in recent.keys) entry.release()
        recent.clear()
        entries.clear()
        count = 0
    }
}
