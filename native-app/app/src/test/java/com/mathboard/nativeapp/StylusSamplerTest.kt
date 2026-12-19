package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.*
import com.mathboard.nativeapp.model.*
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class StylusSamplerTest {
    @Test fun slowWritingHasBoundedLagAndExactExitAtEveryZoom() {
        for (zoom in listOf(.25f, .75f, 1f, 2f, 5f)) {
            val s = StylusSampler()
            val points = mutableListOf(StrokePoint(0f,0f))
            s.begin(0)
            for (i in 1..200) {
                val raw = StrokePoint(i / zoom, 0f, .8f, .35f)
                s.append(points, raw, i * 4L, zoom, false)
                assertTrue(abs(points.last().x - raw.x) * zoom <= .551f)
                assertEquals(raw.tilt, points.last().tilt, 0f)
            }
            val exit = 200.1f / zoom
            s.append(points, StrokePoint(exit, 0f, .08f), 804, zoom, true)
            assertEquals(exit, points.last().x, 0f)
            assertTrue(points.last().pressure > .7f)
        }
    }

    @Test fun fastTurnsAndBacktrackingSurviveAutoStraighten() {
        val s = StylusSampler()
        val points = mutableListOf(StrokePoint(0f,0f))
        s.begin(0)
        val trace = listOf(12f, 30f, 48f, 42f, 65f, 100f)
        trace.forEachIndexed { index, x ->
            s.append(points, StrokePoint(x, 0f), index * 4L, 1f, false)
        }
        s.straighten(points, 1f)
        assertEquals(trace, points.drop(1).map { it.x })
        points.clear()
        points.add(StrokePoint(0f,0f))
        s.begin(0)
        repeat(10) { s.append(points, StrokePoint((it+1)*10f,0f), it * 4L,1f,false) }
        s.straighten(points,1f)
        assertEquals(listOf(0f,100f), points.map { it.x })
    }

    @Test fun pressureIsDampedAndSamplingDoesNotDoublePointCount() {
        val points = mutableListOf(StrokePoint(0f,0f))
        val s = StylusSampler()
        s.begin(0)
        for (i in 1..2400) {
            val p = if (i % 2 == 0) .8f else .2f
            s.append(points, StrokePoint(i * 6f, 1f, p), 4L*i, 1f, false)
            assertTrue(points.last().pressure in .25f.. .75f)
            assertEquals(i * 6f, points.last().x, 0f)
        }
        assertEquals(2401,points.size)
    }

    @Test fun predictionIsShortAndRejectsReversalOrOrthogonalJump() {
        val points = listOf(StrokePoint(0f,0f), StrokePoint(10f,0f))
        assertNull(predictedTip(points,5f,0f,1f))
        assertNull(predictedTip(points,10f,15f,1f))
        assertNull(predictedTip(points,Float.NaN,0f,1f))
        assertEquals(19f, predictedTip(points, 1000f,0f,2f)!!.x,.001f)
    }

    @Test fun cachedEraserMatchesReferenceIncludingArrowHeadsAndOvals() {
        val cache = EraserCandidates()
        for (tool in listOf(ToolType.ARROW, ToolType.PEN, ToolType.OVAL, ToolType.AXES)) {
            val stroke = InkStroke(tool = tool, color = 1, width = 9f, doubleArrow = true,
                points = mutableListOf(StrokePoint(10f,10f),StrokePoint(100f,60f)))
            for (mode in EraserMode.entries) for (i in -20..125 step 4) {
                val e = InkEraser(i.toFloat(),23f,5f)
                assertEquals(e.erase(stroke,mode)?.map { it.points },
                    cache.erase(e,stroke,mode)?.map { it.points })
            }
            cache.clear()
        }
    }
}
