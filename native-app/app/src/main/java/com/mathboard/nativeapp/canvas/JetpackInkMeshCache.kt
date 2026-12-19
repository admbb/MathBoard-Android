package com.mathboard.nativeapp.canvas

import android.graphics.*
import android.util.LruCache
import androidx.ink.brush.InputToolType
import androidx.ink.rendering.android.canvas.CanvasStrokeRenderer
import androidx.ink.strokes.*
import com.mathboard.nativeapp.model.*

/** Native meshes are disposable. Never serialize a native handle or trust an ID alone
 * after a lasso transform, undo or remote edit. */
internal object JetpackInkMeshCache {
    @Volatile var enabled = false
    private data class Entry(val signature: Int, val mesh: Stroke)
    private val cache = object : LruCache<String, Entry>(96_000) {
        override fun sizeOf(key: String, value: Entry) = maxOf(96, value.mesh.inputs.size)
    }
    private val renderer = ThreadLocal.withInitial { CanvasStrokeRenderer.create(JetpackInkTextureStore) }
    private val identity = Matrix()
    private val multiply = Paint().apply { blendMode = BlendMode.MULTIPLY }

    fun clear() = cache.evictAll()
    fun evict(id: String) { cache.remove(id) }
    fun putFinished(ink: InkStroke, mesh: Stroke) {
        if (mesh.inputs.size <= 96000) cache.put(ink.id, Entry(ink.hashCode(), mesh))
    }

    fun toInkStroke(template: InkStroke, mesh: Stroke): InkStroke {
        val input = StrokeInput()
        val points = MutableList(mesh.inputs.size) { i ->
            mesh.inputs.populate(i, input)
            StrokePoint(input.x, input.y, if (input.hasPressure) input.pressure else .5f,
                if (input.hasTilt) input.tiltRadians else 0f)
        }
        // Timing and orientation stay in mesh.inputs. The wire format has four fields.
        return template.copy(points = points)
    }

    fun getOrBuild(ink: InkStroke): Stroke? {
        if (!JetpackInkBrushMapper.canRender(ink) || ink.points.isEmpty() || !ink.width.isFinite() || ink.width <= 0f) return null
        val signature = ink.hashCode()
        cache.get(ink.id)?.let { if (it.signature == signature) return it.mesh }
        val batch = MutableStrokeInputBatch()
        val path = if (ink.tool.isGeometry) ink.outlines().first() else ink.points
        for (i in path.indices) {
            val p = path[i]
            if (!p.x.isFinite() || !p.y.isFinite()) return null
            batch.add(InputToolType.STYLUS, p.x, p.y, i * 4L,
                pressure = p.pressure.takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: .5f, tiltRadians = p.tilt.takeIf { it.isFinite() }?.coerceIn(0f, 1.5707963f) ?: 0f,
                orientationRadians = 0f)
        }
        val mesh = Stroke(JetpackInkBrushMapper.brush(ink), batch)
        if (batch.size <= 96000) cache.put(ink.id, Entry(signature, mesh))
        return mesh
    }

    fun draw(canvas: Canvas, ink: InkStroke): Boolean {
        if (!enabled || !JetpackInkBrushMapper.canRender(ink)) return false
        return try {
            val mesh = getOrBuild(ink) ?: return false
            val saved = if (ink.tool == ToolType.HIGHLIGHTER) canvas.saveLayer(null, multiply) else canvas.save()
            try { renderer.get()!!.draw(canvas, mesh, identity) }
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
