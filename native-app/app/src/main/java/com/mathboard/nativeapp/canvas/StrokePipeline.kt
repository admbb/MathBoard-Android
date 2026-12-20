package com.mathboard.nativeapp.canvas

import android.view.MotionEvent
import com.mathboard.nativeapp.model.*

internal fun interface WorldMapper {
    fun map(x: Float, y: Float, pressure: Float, tilt: Float): StrokePoint
}

internal class StrokePipeline(
    private val screenToWorld: WorldMapper,
    private val onEdge: () -> Unit
) {
    val sampler = StylusSampler()

    // Process batched samples in order, even on UP. After the first exit the visible
    // segment stays in preview until UP commits it once. CANCEL can still discard it.
    fun recordSamples(
        stroke: InkStroke, event: MotionEvent, boundary: PageBoundary?, zoom: Float,
        highlighterStraight: Boolean, nativeWet: Boolean, stylusPen: Boolean
    ): Boolean {
        var strokeEndedAtEdge = false
        val straight = stroke.tool.isGeometry || (stroke.tool == ToolType.HIGHLIGHTER && highlighterStraight)
        val history = event.historySize
        for (i in 0..history) {
            val point = if (i == history)
                screenToWorld.map(event.x, event.y, event.pressure, event.getAxisValue(MotionEvent.AXIS_TILT))
            else screenToWorld.map(event.getHistoricalX(i), event.getHistoricalY(i),
                event.getHistoricalPressure(i), event.getHistoricalAxisValue(MotionEvent.AXIS_TILT, i))
            val end = if (boundary != null && !boundary.contains(point.x, point.y)) {
                strokeEndedAtEdge = true
                onEdge()
                boundary.exit(if (straight) stroke.points.first() else stroke.points.last(), point)
            } else point
            val sampleTime = if (i == history) event.eventTime else event.getHistoricalEventTime(i)
            end.eventTimeMs = sampleTime
            if (straight) {
                if (stroke.points.size > 1) stroke.points[1] = end
                else if (end.x != stroke.points[0].x || end.y != stroke.points[0].y) stroke.points.add(end)
            } else if (nativeWet) {
                if (stroke.points.last() != end) stroke.points.add(end)
            } else if (stylusPen) {
                sampler.append(stroke.points, end, sampleTime, zoom,
                    strokeEndedAtEdge || (i == history && event.actionMasked == MotionEvent.ACTION_UP))
            } else appendIfMoved(stroke, end)
            if (strokeEndedAtEdge) break
        }
        return strokeEndedAtEdge
    }

    private fun appendIfMoved(stroke: InkStroke, pt: StrokePoint) {
        val prev = stroke.points.lastOrNull()
        if (prev == null || (pt.x-prev.x)*(pt.x-prev.x) + (pt.y-prev.y)*(pt.y-prev.y) >= 0.49f) {
            stroke.points.add(pt)
        }
    }
}
