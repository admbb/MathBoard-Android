package com.mathboard.nativeapp.canvas

import android.graphics.*
import androidx.ink.geometry.ImmutableAffineTransform
import androidx.ink.geometry.PartitionedMesh
import androidx.ink.storage.decode
import java.util.Base64
import androidx.collection.LruCache
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.*
import com.mathboard.nativeapp.model.*

/** Native meshes are disposable. Never serialize a native handle or trust an ID alone
 * after a lasso transform, undo or remote edit. */
internal fun strokeSignature(ink: InkStroke): Int = with(ink) {
    var hash = id.hashCode()
    fun add(value: Int) { hash = 31 * hash + value }
    add(tool.ordinal); add(nibStyle.ordinal); add(color); add(alpha); add(width.toBits())
    add(dashed.hashCode()); add(filled.hashCode()); add(doubleArrow.hashCode())
    add(meshX.toBits()); add(meshY.toBits()); add(meshWidth.toBits())
    add(inkMeshB64.length); add(System.identityHashCode(inkMeshB64))
    add(points.size)
    if (points.isNotEmpty()) {
        add(points.first().hashCode()); add(points[points.size / 2].hashCode()); add(points.last().hashCode())
    }
    hash
}

internal object JetpackInkMeshCache {
    var enabled: Boolean
        get() = JetpackInkBrushMapper.enabled
        set(value) { JetpackInkBrushMapper.enabled = value }
    private data class Entry(val signature: Int, val mesh: Stroke)
    private val cache = object : LruCache<String, Entry>(96_000) {
        override fun sizeOf(key: String, value: Entry) = maxOf(96, value.mesh.inputs.size)
    }
    private val renderer = ThreadLocal.withInitial { CanvasStrokeRenderer.create(JetpackInkTextureStore) }
    private val identity by lazy { Matrix() }
    private val multiply by lazy { Paint().apply { blendMode = BlendMode.MULTIPLY } }

    fun clear() = cache.evictAll()
    fun evict(id: String) { cache.remove(id) }
    fun putFinished(ink: InkStroke, mesh: Stroke) {
        if (mesh.inputs.size <= 96000) cache.put(ink.id, Entry(strokeSignature(ink), mesh))
    }

    fun existing(ink: InkStroke): Stroke? =
        cache.get(ink.id)?.takeIf { it.signature == strokeSignature(ink) }?.mesh

    fun toInkStroke(template: InkStroke, mesh: Stroke): InkStroke {
        return template.copy(points = JetpackInkBridge.extractStrokePoints(mesh.inputs))
    }

    fun getOrBuild(ink: InkStroke): Stroke? {
        if (!JetpackInkBrushMapper.canRender(ink) || ink.points.isEmpty() || !ink.width.isFinite() || ink.width <= 0f) return null
        val signature = strokeSignature(ink)
        cache.get(ink.id)?.let { if (it.signature == signature) return it.mesh }
        val batch = JetpackInkBridge.batch(ink) ?: return null
        val brush = JetpackInkBrushMapper.brush(ink)
        val mesh = if (!ink.hasCustomMesh) Stroke(brush, batch) else {
            require(ink.inkMeshB64.length <= 8_388_608)
            val shape = PartitionedMesh.decode(Base64.getDecoder().decode(ink.inkMeshB64))
            require(shape.getRenderGroupCount() == 1)
            Stroke(brush, batch, shape)
        }
        if (batch.size <= 96000) cache.put(ink.id, Entry(signature, mesh))
        return mesh
    }

    fun draw(canvas: Canvas, ink: InkStroke): Boolean {
        if (!enabled || !JetpackInkBrushMapper.canRender(ink)) return false
        return try {
            val mesh = getOrBuild(ink) ?: return false
            val tx = ink.meshTransform()
            val saved = if (ink.tool == ToolType.HIGHLIGHTER) {
                val box = mesh.shape.computeBoundingBox() ?: return false
                val bounds = android.graphics.RectF(
                    box.xMin * tx.m00 + tx.m20, box.yMin * tx.m11 + tx.m21,
                    box.xMax * tx.m00 + tx.m20, box.yMax * tx.m11 + tx.m21)
                bounds.sort()
                bounds.inset(-2f, -2f)
                canvas.saveLayer(bounds, multiply)
            } else canvas.save()
            try {
                if (ink.hasCustomMesh) {
                    canvas.translate(tx.m20, tx.m21)
                    canvas.scale(tx.m00, tx.m11)
                }
                renderer.get()!!.draw(canvas, mesh, identity)
            }
            finally { canvas.restoreToCount(saved) }
            true
        } catch (_: IllegalArgumentException) {
            false
        } catch (e: RuntimeException) {
            disable(e)
        } catch (e: LinkageError) {
            disable(e)
        }
    }

    fun disable(error: Throwable): Boolean {
        enabled = false
        clear()
        android.util.Log.w("MathBoardInk", "Falling back to Canvas", error)
        return false
    }
}

// A cut mesh stays in its original space. Selection moves, duplicate and cross-pane
// copies already transform the first point, while uniform resizing scales the width.
internal fun InkStroke.meshTransform(): ImmutableAffineTransform {
    if (!hasCustomMesh || meshWidth <= 0f || points.isEmpty()) return androidx.ink.geometry.AffineTransform.IDENTITY
    val scale = width / meshWidth
    return ImmutableAffineTransform(scale, 0f, points.first().x - scale * meshX,
        0f, scale, points.first().y - scale * meshY)
}
