package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.StrokePoint
import kotlin.math.abs
import kotlin.math.hypot

/** Corners TL, TR, BL, BR. Cast diagonals in the outline's own aspect ratio.
 * Use the outer crossing on concave loops and a projected fallback for missing rays. */
internal class FreeLassoHandles {
    val x = FloatArray(4)
    val y = FloatArray(4)
    private var valid = false
    fun invalidate() { valid = false }

    fun update(points: List<StrokePoint>) {
        if (valid || points.size < 3) return
        val l = points.minOf { it.x }
        val t = points.minOf { it.y }
        val w = (points.maxOf { it.x } - l).coerceAtLeast(.001f)
        val h = (points.maxOf { it.y } - t).coerceAtLeast(.001f)
        for (index in 0..3) {
            val dx = if (index and 1 == 0) -1f else 1f
            val dy = if (index < 2) -1f else 1f
            var best = Float.NEGATIVE_INFINITY
            var a = points.last()
            for (i in points.indices) {
                val b = points[i]
                val ax = (a.x-l)*2/w-1
                val ay = (a.y-t)*2/h-1
                val vx = (b.x-a.x)*2/w
                val vy = (b.y-a.y)*2/h
                val det = vx*dy-vy*dx
                val u = if (abs(det) > 1e-6f) (ay*dx-ax*dy)/det else -1f
                val onRay = u in 0f..1f && (ax+u*vx)*dx >= 0f
                val k = if (onRay) u else (((dx-ax)*vx+(dy-ay)*vy) /
                    (vx*vx+vy*vy).coerceAtLeast(1e-12f)).coerceIn(0f,1f)
                val score = if (onRay) 1f + (ax+k*vx)*dx else -hypot(ax+k*vx-dx,ay+k*vy-dy)
                if (score > best) {
                    x[index] = a.x+k*(b.x-a.x)
                    y[index] = a.y+k*(b.y-a.y)
                    best = score
                }
                a = b
            }
        }
        valid = true
    }

    fun visible(i: Int, unit: Float): Boolean {
        for (j in 0 until i) if (hypot(x[i]-x[j], y[i]-y[j]) < 10f*unit) return false
        return true
    }

    fun hit(px: Float, py: Float, unit: Float): Int {
        var best = -1
        var distance = 16f*unit
        for (i in 0..3) {
            if (!visible(i, unit)) continue
            val r = hypot(x[i]-x[3-i], y[i]-y[3-i])
            val d = hypot(x[i]-px, y[i]-py)
            if (d <= distance && d <= maxOf(5f*unit, .28f*r)) {
                best = i
                distance = d
            }
        }
        return best
    }
}
