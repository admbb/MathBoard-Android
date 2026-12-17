package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.StrokePoint
import kotlin.math.max
import kotlin.math.min

/** Page coordinates are independent of the viewport, zoom, and PDF bitmap resolution. */
internal class PageBoundary(val width: Float, val height: Float) {
    fun contains(x: Float, y: Float) = x in 0f..width && y in 0f..height

    // Intersect the segment with the page. A single parameter preserves the direction of the pen.
    fun exit(from: StrokePoint, to: StrokePoint): StrokePoint {
        if (contains(to.x, to.y)) return to
        fun ratio(a: Float, b: Float, limit: Float): Double = when {
            b < 0f -> a.toDouble() / (a.toDouble() - b)
            b > limit -> (limit.toDouble() - a) / (b.toDouble() - a)
            else -> 1.0
        }
        val tx = ratio(from.x, to.x, width)
        val ty = ratio(from.y, to.y, height)
        val t = min(tx, ty)
        fun lerp(a: Float, b: Float) = (a * (1.0 - t) + b * t).toFloat()
        val x = if (tx == t) (if (to.x < 0f) 0f else width) else lerp(from.x, to.x)
        val y = if (ty == t) (if (to.y < 0f) 0f else height) else lerp(from.y, to.y)
        return StrokePoint(x, y,
            lerp(from.pressure, to.pressure), lerp(from.tilt, to.tilt))
    }

    /** Restrict an eraser's segment interval to the part on the page, including crossings
     * where both end points were drawn outside on the infinite canvas. */
    fun intersect(a: StrokePoint, b: StrokePoint, start: Float, end: Float): Pair<Float, Float>? {
        var lo = start
        var hi = end
        fun axis(x: Float, y: Float, limit: Float): Boolean {
            if (x == y) return x in 0f..limit
            val t0 = -x / (y - x)
            val t1 = (limit - x) / (y - x)
            lo = max(lo, min(t0, t1))
            hi = min(hi, max(t0, t1))
            return lo < hi
        }
        return if (axis(a.x,b.x,width) && axis(a.y,b.y,height)) lo to hi else null
    }

    // Limit the translation of the group as a whole. Never pull a pre-existing overhang
    // farther off the paper or jump the group when the first move arrives.
    fun translation(delta: Float, low: Float, high: Float, limit: Float): Float {
        if (high - low > limit) {
            return delta.coerceIn(min(0f, limit - high), max(0f, -low))
        }
        return delta.coerceIn(min(0f, -low), max(0f, limit - high))
    }
}
