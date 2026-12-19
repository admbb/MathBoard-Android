package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.StrokePoint
import kotlin.math.abs
import kotlin.math.sqrt

/** One filter per pane. Time is the hardware sample timestamp, including batched events.
 * Distances are measured on screen so zooming in never increases the nib's dead zone.
 * No lookahead: submitted points are immutable, including during room broadcasts. */
internal class StylusSampler {
    private var lastTime = 0L
    private var pathLength = 0f

    fun begin(time: Long) {
        lastTime = time
        pathLength = 0f
    }

    fun append(points: MutableList<StrokePoint>, raw: StrokePoint, time: Long, zoom: Float, final: Boolean) {
        val prev = points.last()
        val dx = raw.x - prev.x
        val dy = raw.y - prev.y
        val distance2 = (dx * dx + dy * dy) * zoom * zoom
        if (!distance2.isFinite() || distance2 == 0f || (!final && distance2 < .25f)) return
        val dt = (time - lastTime).coerceIn(1L, 32L).toFloat()
        lastTime = time
        val distance = sqrt(distance2)
        val speed = distance / dt
        // Suppress subpixel noise at low speed. No positional filtering on fast sweeps,
        // pen-up or a clipped A4 exit. Never defer the tip by more than 0.55 screen px.
        val lag = if (final || speed >= 1.2f || dt >= 20f) 0f
            else minOf(.55f / distance, .38f * (1f - speed / 1.2f))
        val pressure = if (final && raw.pressure <= .08f) prev.pressure
            else prev.pressure + (raw.pressure - prev.pressure) * (dt / (dt + 3f))
        points.add(if (lag == 0f && raw.pressure == pressure) raw
            else StrokePoint(raw.x - dx * lag, raw.y - dy * lag, pressure, raw.tilt).apply { eventTimeMs = time })
        pathLength += distance * (1f - lag)
    }

    // Only consider a nearly straight, deliberate line. Reject curved handwriting and
    // backtracking in constant time before testing the perpendicular error.
    fun straighten(points: MutableList<StrokePoint>, zoom: Float) {
        if (points.size < 6) return
        val a = points.first()
        val b = points.last()
        val dx = b.x - a.x
        val dy = b.y - a.y
        val length = sqrt(dx * dx + dy * dy)
        if (length * zoom < 64f || pathLength > length * zoom * 1.025f) return
        val limit = length * 1.75f / zoom
        var previous = 0f
        for (i in 1 until points.lastIndex) {
            val p = points[i]
            val x = p.x - a.x
            val y = p.y - a.y
            val along = x * dx + y * dy
            if (along < previous || along > length * length || abs(x * dy - y * dx) > limit) return
            previous = along
        }
        points.clear()
        points.add(a)
        points.add(b)
    }
}

// The fallback renderer can use a prediction; never persist it or extrapolate into a turn.
internal fun predictedTip(points: List<StrokePoint>, x: Float, y: Float, zoom: Float): StrokePoint? {
    if (points.size < 2) return null
    val end = points.last()
    val prev = points[points.lastIndex - 1]
    val dx = x - end.x
    val dy = y - end.y
    val vx = end.x - prev.x
    val vy = end.y - prev.y
    val dot = vx * dx + vy * dy
    val d2 = dx * dx + dy * dy
    val v2 = vx * vx + vy * vy
    if (!d2.isFinite() || dot <= 0f || dot * dot < .72f * v2 * d2) return null
    val scale = sqrt(minOf(1f, 4f * v2 / d2, 324f / (zoom * zoom * d2)))
    return end.copy(x = end.x + dx * scale, y = end.y + dy * scale)
}
