package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import kotlin.math.sqrt
import androidx.ink.geometry.AffineTransform
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.brush.InputToolType
import androidx.ink.strokes.*
import androidx.ink.storage.encode
import java.util.Base64

/** Clip centerline segments against a circular eraser in document coordinates. */
internal class InkEraser(val x: Float, val y: Float, val radius: Float, private val page: PageBoundary? = null,
                         val fromX: Float = x, val fromY: Float = y) {
    private val mask by lazy {
        val batch = MutableStrokeInputBatch()
        batch.add(InputToolType.STYLUS, fromX, fromY, 0L)
        if (fromX != x || fromY != y) batch.add(InputToolType.STYLUS, x, y, 4L)
        val pen = InkStroke(tool = ToolType.PEN, color = -1, width = 2 * radius,
            nibStyle = PenNibStyle.BALLPOINT)
        Stroke(JetpackInkBrushMapper.brush(pen), batch).shape
    }

    @OptIn(ExperimentalInkEraserApi::class)
    private fun eraseMesh(ink: InkStroke, mesh: Stroke, mode: EraserMode): List<InkStroke>? {
        val tx = ink.meshTransform()
        val id = AffineTransform.IDENTITY
        val box = mesh.shape.computeBoundingBox() ?: return null
        if (maxOf(fromX,x) + radius < box.xMin * tx.m00 + tx.m20 ||
            minOf(fromX,x) - radius > box.xMax * tx.m00 + tx.m20 ||
            maxOf(fromY,y) + radius < box.yMin * tx.m11 + tx.m21 ||
            minOf(fromY,y) - radius > box.yMax * tx.m11 + tx.m21) return null
        if (!mesh.shape.intersects(mask, tx, id)) return null
        if (mode == EraserMode.STROKE) return emptyList()
        val cut = mesh.subtract(mask, id, tx)
        if (cut.shape.computeBoundingBox() == null) return emptyList()
        val source = ink.outlines().first()
        return cut.split(tx, .01f).mapNotNull { part ->
            val b = part.shape.computeBoundingBox() ?: return@mapNotNull null
            val l = b.xMin * tx.m00 + tx.m20
            val t = b.yMin * tx.m11 + tx.m21
            // split() retains ALL original inputs. Clip a legacy centerline per component
            // so OCR and older viewers do not repeat the whole original stroke.
            val bounds = PageBoundary(b.width * tx.m00, b.height * tx.m11)
            val path = mutableListOf<StrokePoint>()
            for (i in 1 until source.size) {
                val a = source[i-1]
                val z = source[i]
                val interval = bounds.intersect(a.copy(x=a.x-l,y=a.y-t), z.copy(x=z.x-l,y=z.y-t), 0f, 1f) ?: continue
                val p = interpolate(a,z,interval.first)
                if (path.lastOrNull() != p) path.add(p)
                path.add(interpolate(a,z,interval.second))
            }
            if (path.isEmpty()) path.add(StrokePoint(l + bounds.width / 2, t + bounds.height / 2))
            val pen = if (ink.tool.isGeometry) ToolType.PEN else ink.tool
            ink.copy(id = java.util.UUID.randomUUID().toString(), points = path,
                tool = pen, nibStyle = if (ink.tool.isGeometry) PenNibStyle.BALLPOINT else ink.nibStyle,
                inkFormatVersion = 2, inkInputsB64 = "",
                inkMeshB64 = Base64.getEncoder().encodeToString(part.shape.encode()),
                meshX = (path.first().x - tx.m20) / tx.m00,
                meshY = (path.first().y - tx.m21) / tx.m11,
                meshWidth = ink.width / tx.m00)
        }
    }

    private val r2 = radius.toDouble() * radius

    private fun inside(p: StrokePoint): Boolean {
        val dx = (p.x - x).toDouble()
        val dy = (p.y - y).toDouble()
        return dx * dx + dy * dy < r2 && page?.contains(p.x,p.y) != false
    }

    // Return the part of AB inside the circle as parameters on [0,1].
    private fun cut(a: StrokePoint, b: StrokePoint): Pair<Float, Float>? {
        if ((a.x < x-radius && b.x < x-radius) || (a.x > x+radius && b.x > x+radius) ||
            (a.y < y-radius && b.y < y-radius) || (a.y > y+radius && b.y > y+radius)) return null
        val dx = (b.x - a.x).toDouble()
        val dy = (b.y - a.y).toDouble()
        val ax = (x - a.x).toDouble()
        val ay = (y - a.y).toDouble()
        val len2 = dx * dx + dy * dy
        if (len2 == 0.0) return if (inside(a)) 0f to 1f else null
        val center = (ax * dx + ay * dy) / len2
        val cross = ax * dy - ay * dx
        val discriminant = r2 * len2 - cross * cross
        if (discriminant <= 0.0) return null
        val half = sqrt(discriminant) / len2
        val start = (center - half).toFloat().coerceAtLeast(0f)
        val end = (center + half).toFloat().coerceAtMost(1f)
        if (start >= end) return null
        return if (page == null) start to end else page.intersect(a, b, start, end)
    }

    private fun interpolate(a: StrokePoint, b: StrokePoint, t: Float) = StrokePoint(
        a.x + (b.x-a.x)*t, a.y + (b.y-a.y)*t,
        a.pressure + (b.pressure-a.pressure)*t, a.tilt + (b.tilt-a.tilt)*t
    )

    private fun hit(path: List<StrokePoint>): Boolean {
        if (path.size == 1) return inside(path.first())
        for (i in 1 until path.size) if (cut(path[i-1], path[i]) != null) return true
        return false
    }

    // null means untouched. An empty result means the entire stroke was erased.
    fun erase(stroke: InkStroke, mode: EraserMode,
              paths: List<List<StrokePoint>> = stroke.outlines()): List<InkStroke>? {
        if (JetpackInkBrushMapper.enabled) {
            try {
                JetpackInkMeshCache.getOrBuild(stroke)?.let { return eraseMesh(stroke, it, mode) }
            } catch (_: RuntimeException) {
                if (stroke.hasCustomMesh) return null
            } catch (e: LinkageError) { JetpackInkMeshCache.disable(e) }
        }
        if (!paths.any(::hit)) return null
        if (mode == EraserMode.STROKE) return emptyList()
        if (stroke.hasCustomMesh) return null
        val result = mutableListOf<InkStroke>()
        val shape = paths.first() !== stroke.points
        for (path in paths) {
            var piece = mutableListOf<StrokePoint>()
            fun finish() {
                if (piece.size >= 2) {
                    if (shape) {
                        // Remaining shape edges must not regenerate the original closed geometry.
                        for (i in 1 until piece.size) result.add(stroke.copy(
                            id = java.util.UUID.randomUUID().toString(), tool = ToolType.LINE,
                            points = mutableListOf(piece[i-1], piece[i]), filled = false,
                            doubleArrow = false))
                    } else result.add(stroke.copy(id = java.util.UUID.randomUUID().toString(), points = piece))
                }
                piece = mutableListOf()
            }
            if (path.isEmpty()) continue
            if (!inside(path.first())) piece.add(path.first())
            for (i in 1 until path.size) {
                val a = path[i-1]
                val b = path[i]
                val range = cut(a, b)
                if (range != null) {
                    if (range.first > 0f) piece.add(interpolate(a,b,range.first))
                    finish()
                    if (range.second < 1f) piece.add(interpolate(a,b,range.second))
                }
                if (!inside(b)) piece.add(b)
            }
            finish()
        }
        return result
    }
}

/** Outlines and bounds are valid only for this eraser gesture. Identity keys avoid
 * hashing every sample in a data-class stroke on every MOVE. */
internal class EraserCandidates {
    private class Entry(stroke: InkStroke) {
        val paths = stroke.outlines()
        var left = Float.POSITIVE_INFINITY
        var right = Float.NEGATIVE_INFINITY
        var top = Float.POSITIVE_INFINITY
        var bottom = Float.NEGATIVE_INFINITY
        init {
            for (path in paths) for (i in path.indices) {
                val p = path[i]
                left = minOf(left, p.x)
                right = maxOf(right, p.x)
                top = minOf(top, p.y)
                bottom = maxOf(bottom, p.y)
            }
        }
    }
    private val entries = java.util.IdentityHashMap<InkStroke, Entry>()
    fun clear() = entries.clear()
    fun erase(eraser: InkEraser, stroke: InkStroke, mode: EraserMode): List<InkStroke>? {
        val e = entries.getOrPut(stroke) { Entry(stroke) }
        val r = eraser.radius + stroke.width * 3f + maxOf(kotlin.math.abs(eraser.fromX-eraser.x), kotlin.math.abs(eraser.fromY-eraser.y))
        if (!stroke.hasCustomMesh && (eraser.x + r < e.left || eraser.x - r > e.right ||
            eraser.y + r < e.top || eraser.y - r > e.bottom)) return null
        return eraser.erase(stroke, mode, e.paths)?.also { entries.remove(stroke) }
    }
}

/** A single writer owns the private copy during a precision gesture. MOVE never
 * waits on mesh subtraction or encoding. Publish only if the original page is
 * still current, so a remote edit cannot be overwritten by a stale snapshot. */
internal class PrecisionPass(private val page: NotePage, private val markersOnly: Boolean) {
    private val originals = page.strokes.toList()
    private val work = originals.mapTo(mutableListOf()) { it.copy(points = it.points.toMutableList()) }
    private val candidates = EraserCandidates()
    private val queue = java.util.concurrent.ConcurrentLinkedQueue<InkEraser>()
    private var pending: java.util.concurrent.Future<*>? = null
    @Volatile private var revision = 0
    private var shown = 0
    private var published = originals

    fun add(mask: InkEraser) { queue.add(mask) }
    fun publish(current: NotePage, finish: Boolean, beforeChange: () -> Unit) {
        if (current !== page) return
        do {
            val job = pending
            if (!finish && job != null && !job.isDone) return
            try { job?.get() } catch (e: java.util.concurrent.ExecutionException) {
                android.util.Log.w("MathBoardInk", "Precision pass interrupted", e)
                return
            }
            pending = null
            if (shown != revision) {
                if (page.strokes.size != published.size ||
                    published.indices.any { page.strokes[it] !== published[it] }) return
                beforeChange()
                // Copy changed pieces for the UI. Native work never mutates source points.
                val next = work.toList()
                page.strokes.clear()
                page.strokes.addAll(next)
                published = next
                shown = revision
            }
            if (queue.isEmpty()) return
            pending = worker.submit {
                while (true) {
                    val mask = queue.poll() ?: break
                    val it = work.listIterator()
                    while (it.hasNext()) {
                        val s = it.next()
                        if (markersOnly && s.tool != ToolType.HIGHLIGHTER) continue
                        val parts = candidates.erase(mask, s, EraserMode.PRECISION) ?: continue
                        JetpackInkMeshCache.evict(s.id)
                        it.remove()
                        parts.forEach(it::add)
                        revision++
                    }
                }
            }
        } while (finish)
    }

    fun cancel() { queue.clear() }

    private companion object {
        val worker = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "Ink precision").apply { isDaemon = true }
        }
    }
}
