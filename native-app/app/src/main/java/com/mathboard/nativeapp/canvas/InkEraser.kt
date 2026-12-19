package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import kotlin.math.sqrt

/** Clip centerline segments against a circular eraser in document coordinates. */
internal class InkEraser(val x: Float, val y: Float, val radius: Float, private val page: PageBoundary? = null) {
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
        if (!paths.any(::hit)) return null
        if (mode == EraserMode.STROKE) return emptyList()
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
        val r = eraser.radius
        if (eraser.x + r < e.left || eraser.x - r > e.right ||
            eraser.y + r < e.top || eraser.y - r > e.bottom) return null
        return eraser.erase(stroke, mode, e.paths)?.also { entries.remove(stroke) }
    }
}
