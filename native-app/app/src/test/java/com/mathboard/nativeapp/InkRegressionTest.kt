package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.Graphite
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.NotebookJson
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InkRegressionTest {
    @Test fun pencilTiltAndPressure() {
        assertTrue(Graphite.width(3f, .5f, 1f) > Graphite.width(3f, .5f, 0f) * 2)
        assertTrue(Graphite.opacity(185, .5f, 1f) < Graphite.opacity(185, .5f, 0f))
        assertTrue(Graphite.opacity(185, .8f, 0f) > Graphite.opacity(185, .2f, 0f))
        assertTrue(PencilGrade.entries.map { Graphite.opacity(it.alpha, .8f, 0f) }.zipWithNext().all { it.first < it.second })
    }

    @Test fun roundTripAndLegacyInk() {
        val doc = NotebookDoc()
        val strokes = doc.pages.first().strokes
        for (tool in listOf(ToolType.PEN, ToolType.PENCIL, ToolType.LINE, ToolType.RECT, ToolType.ARROW)) {
            strokes.add(InkStroke(tool = tool, color = -1, width = 3f, nibStyle = PenNibStyle.CALLIGRAPHY,
                dashed = tool == ToolType.LINE, filled = tool == ToolType.RECT, doubleArrow = tool == ToolType.ARROW,
                points = mutableListOf(StrokePoint(2f, 3f, .7f, .85f))))
        }
        val json = JSONObject(NotebookJson.toJson(doc).toString())
        assertEquals(strokes, NotebookJson.fromJson(json).pages.first().strokes)
        val old = json.getJSONArray("pages").getJSONObject(0).getJSONArray("strokes").getJSONObject(0)
        old.remove("nibStyle")
        old.remove("dashed")
        old.remove("filled")
        old.remove("doubleArrow")
        old.getJSONArray("pts").getJSONArray(0).remove(3)
        val restored = NotebookJson.fromJson(json).pages.first().strokes.first()
        assertEquals(PenNibStyle.FOUNTAIN, restored.nibStyle)
        assertFalse(restored.dashed)
        assertFalse(restored.filled)
        assertFalse(restored.doubleArrow)
        assertEquals(StrokePoint(2f, 3f, .7f), restored.points.first())
    }
}
