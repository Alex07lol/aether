package yt.ren.astatine.render.geometry

import net.minecraft.client.render.model.ModelPart
import net.minecraft.client.render.model.Polygon
import net.minecraft.client.render.vertex.BufferBuilder
import net.minecraft.client.render.vertex.DefaultVertexFormat
import org.lwjgl.opengl.GL11.GL_QUADS
import yt.ren.astatine.Native
import yt.ren.astatine.memory.Memory
import yt.ren.astatine.mixin.model.BoxAccessor
import yt.ren.astatine.mixin.model.PolygonAccessor

object ModelBaker {
    private val builder = BufferBuilder(4096)

    @JvmStatic
    fun bake(part: ModelPart, scale: Float): Long {
        builder.begin(GL_QUADS, DefaultVertexFormat.ENTITY)
        for (box in part.boxes) {
            for (polygon in (box as BoxAccessor).astatineFaces) emit(polygon, scale)
        }
        builder.end()
        val count = builder.vertexCount
        val mesh = if (count > 0) {
            Native.uploadMesh(VertexLayouts.of(DefaultVertexFormat.ENTITY), Memory.address(builder.buffer), count)
        } else {
            0L
        }
        builder.clear()
        return mesh
    }

    @JvmStatic
    fun vertexCount(part: ModelPart): Int = part.boxes.sumOf { (it as BoxAccessor).astatineFaces.size * 4 }

    // Keep the end of a limb rigid for held items. At the shoulder or hip
    // blend a small amount of the stationary socket into the rotating limb.
    @JvmStatic
    fun limb(part: ModelPart): WeightedRig? {
        val count = vertexCount(part)
        if (count !in 1..65536) return null
        val indices = IntArray(count * 4)
        val weights = FloatArray(count * 4)
        var i = 0
        for (box in part.boxes) for (face in (box as BoxAccessor).astatineFaces) {
            for (v in 0 until 4) {
                val y = face.vertices[v].pos.y.toFloat()
                weights[i] = 0.12f * (1f - kotlin.math.abs(y) / 5f).coerceIn(0f, 1f)
                weights[i + 1] = 1f - weights[i]
                indices[i + 1] = 1
                i += 4
            }
        }
        return WeightedRig(intArrayOf(-1, 0), arrayOf(org.joml.Matrix4f(), org.joml.Matrix4f()), indices, weights)
    }

    private fun emit(polygon: Polygon, scale: Float) {
        val edge = polygon.vertices[1].pos.subtractFrom(polygon.vertices[0].pos)
        val other = polygon.vertices[1].pos.subtractFrom(polygon.vertices[2].pos)
        val normal = other.cross(edge).normalize()
        val sign = if ((polygon as PolygonAccessor).astatineFlipNormal) -1.0f else 1.0f
        val x = normal.x.toFloat() * sign
        val y = normal.y.toFloat() * sign
        val z = normal.z.toFloat() * sign
        for (i in 0 until 4) {
            val vertex = polygon.vertices[i]
            builder.vertex(vertex.pos.x * scale, vertex.pos.y * scale, vertex.pos.z * scale)
                .texture(vertex.u.toDouble(), vertex.v.toDouble())
                .normal(x, y, z)
                .nextVertex()
        }
    }
}
