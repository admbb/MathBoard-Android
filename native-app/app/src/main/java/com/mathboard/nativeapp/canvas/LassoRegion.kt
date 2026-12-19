package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.model.ToolType
import kotlin.math.*
import androidx.ink.brush.InputToolType
import androidx.ink.geometry.*
import androidx.ink.geometry.Intersection.intersects
import androidx.ink.strokes.MutableStrokeInputBatch
import androidx.ink.strokes.createClosedShape

/** World coordinates. Touching an edge counts, including segments with no samples inside. */
internal class LassoRegion(points: List<StrokePoint>, private val rectangular: Boolean) {
    private val left = points.minOf { it.x }
    private val right = points.maxOf { it.x }
    private val top = points.minOf { it.y }
    private val bottom = points.maxOf { it.y }
    private val polygon = if (rectangular) corners(left, top, right, bottom) else points

    private fun corners(l: Float, t: Float, r: Float, b: Float) =
        listOf(StrokePoint(l, t), StrokePoint(r, t), StrokePoint(r, b), StrokePoint(l, b))

    private inline fun anyEdge(test: (StrokePoint, StrokePoint) -> Boolean): Boolean {
        var a = polygon.last()
        for (b in polygon) {
            if (test(a, b)) return true
            a = b
        }
        return false
    }

    private fun cross(a: StrokePoint, b: StrokePoint, x: Float, y: Float) =
        (b.x - a.x).toDouble() * (y - a.y) - (b.y - a.y).toDouble() * (x - a.x)

    fun contains(x: Float, y: Float): Boolean {
        if (x < left || x > right || y < top || y > bottom) return false
        if (rectangular) return true
        var inside = false
        val boundary = anyEdge { a, b ->
            if (y < min(a.y, b.y) || y > max(a.y, b.y)) return@anyEdge false
            val side = cross(a, b, x, y)
            if (abs(side) < 1e-6 && x >= min(a.x, b.x) && x <= max(a.x, b.x)) return@anyEdge true
            if ((a.y > y) != (b.y > y) && (side > 0) == (b.y > a.y)) inside = !inside
            false
        }
        return boundary || inside
    }

    private fun crosses(a: StrokePoint, b: StrokePoint): Boolean {
        val x0 = min(a.x, b.x)
        val x1 = max(a.x, b.x)
        val y0 = min(a.y, b.y)
        val y1 = max(a.y, b.y)
        if (x1 < left || x0 > right || y1 < top || y0 > bottom) return false
        return anyEdge { c, d ->
            x1 >= min(c.x, d.x) && x0 <= max(c.x, d.x) &&
                y1 >= min(c.y, d.y) && y0 <= max(c.y, d.y) &&
                cross(a,b,c.x,c.y) * cross(a,b,d.x,d.y) <= 0 &&
                cross(c,d,a.x,a.y) * cross(c,d,b.x,b.y) <= 0
        }
    }

    fun intersectsStroke(points: List<StrokePoint>): Boolean {
        val first = points.firstOrNull() ?: return false
        if (contains(first.x, first.y)) return true
        for (i in 1 until points.size) if (crosses(points[i - 1], points[i])) return true
        return false
    }

    fun intersectsBox(left: Float, top: Float, right: Float, bottom: Float): Boolean {
        if (right < this.left || left > this.right || bottom < this.top || top > this.bottom) return false
        if (rectangular || contains(left, top)) return true
        val p = polygon.first()
        if (p.x in left..right && p.y in top..bottom) return true
        val box = corners(left, top, right, bottom)
        return intersectsStroke(box) || crosses(box.last(), box.first())
    }

    private val box by lazy { ImmutableBox.fromTwoPoints(ImmutableVec(left, top), ImmutableVec(right, bottom)) }
    private val area by lazy {
        val batch = MutableStrokeInputBatch()
        (polygon + polygon.first()).forEachIndexed { index, p ->
            batch.add(InputToolType.STYLUS, p.x, p.y, index.toLong())
        }
        batch.createClosedShape()
    }

    fun hits(stroke: InkStroke): Boolean {
        if (JetpackInkBrushMapper.enabled && polygon.size >= 3) {
            try {
                JetpackInkMeshCache.getOrBuild(stroke)?.shape?.let { shape ->
                    val tx = stroke.meshTransform()
                    if (!shape.intersects(box, tx)) return false
                    return rectangular || shape.intersects(area, tx, AffineTransform.IDENTITY)
                }
            } catch (_: RuntimeException) {
                // Degenerate freehand polygons still support the original edge query.
            } catch (e: LinkageError) { JetpackInkMeshCache.disable(e) }
        }
        return stroke.outlines().any { intersectsStroke(it) }
    }
}

/** Shape tools store two defining points, not a diagonal stroke. */
internal fun InkStroke.outlines(): List<List<StrokePoint>> {
    if (points.size < 2 || tool !in shapeTools) return listOf(points)
    val a = points.first()
    val b = points.last()
    val l = min(a.x,b.x)
    val r = max(a.x,b.x)
    val t = min(a.y,b.y)
    val bottom = max(a.y,b.y)
    val x = (l+r)/2
    val y = (t+bottom)/2
    fun p(x: Float, y: Float) = StrokePoint(x,y)
    return when (tool) {
        ToolType.RECT -> listOf(listOf(p(l,t),p(r,t),p(r,bottom),p(l,bottom),p(l,t)))
        ToolType.TRIANGLE -> listOf(listOf(p(x,t),p(l,bottom),p(r,bottom),p(x,t)))
        ToolType.OVAL -> listOf((0..96).map {
            val angle = 2*PI*it/96
            p(x+(r-x)*cos(angle).toFloat(), y+(bottom-y)*sin(angle).toFloat())
        })
        ToolType.AXES -> listOf(listOf(p(l,y),p(r,y)), listOf(p(x,bottom),p(x,t)),
            listOf(p(r-14,y-7),p(r,y),p(r-14,y+7)), listOf(p(x-7,t+14),p(x,t),p(x+7,t+14)))
        ToolType.ARROW -> {
            val angle = atan2(b.y-a.y,b.x-a.x)
            val len = max(16f,width*4.5f)
            fun head(tip: StrokePoint, sign: Float): List<StrokePoint> {
                fun wing(d: Float) = p(tip.x-sign*len*cos(angle+d), tip.y-sign*len*sin(angle+d))
                return listOf(wing(-.45f), tip, wing(.45f))
            }
            buildList {
                add(listOf(a,b))
                add(head(b, 1f))
                if (doubleArrow) add(head(a, -1f))
            }
        }
        else -> listOf(points)
    }
}

private val shapeTools = setOf(ToolType.RECT, ToolType.TRIANGLE, ToolType.OVAL, ToolType.AXES, ToolType.ARROW)
