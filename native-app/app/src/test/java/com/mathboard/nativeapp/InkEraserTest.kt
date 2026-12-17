package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.NotebookJson
import org.junit.Assert.*
import org.junit.Test

class InkEraserTest {
    private val line = InkStroke(tool = ToolType.LINE, color = 0, width = 2f, points = mutableListOf(
        StrokePoint(0f,0f,0f,0f), StrokePoint(100f,0f,1f,1f)))
    private val circle = InkEraser(50f, 0f, 10f)

    @Test fun sparseLine() {
        assertTrue(circle.erase(line, EraserMode.STROKE)!!.isEmpty())
        val pieces = circle.erase(line, EraserMode.PRECISION)!!
        assertEquals(2, pieces.size)
        assertEquals(40f, pieces.first().points.last().x, .001f)
        assertEquals(.6f, pieces.last().points.first().tilt, .001f)
        assertEquals(.4f, pieces.first().points.last().pressure, .001f)
        assertNull(circle.erase(pieces.first(), EraserMode.PRECISION))
    }

    @Test fun rectangleEdgesOnly() {
        val rect = line.copy(tool = ToolType.RECT, filled = true, dashed = true, points = mutableListOf(StrokePoint(0f,0f),StrokePoint(100f,100f)))
        assertNull(InkEraser(50f,50f,10f).erase(rect, EraserMode.STROKE))
        val pieces = circle.erase(rect, EraserMode.PRECISION)!!
        assertEquals(5, pieces.size)
        assertTrue(pieces.all { it.tool == ToolType.LINE })
        assertTrue(pieces.all { it.dashed })
        assertTrue(pieces.all { !it.filled && !it.doubleArrow })
    }

    @Test fun sizeInScreenPixels() {
        fun size(tool: ToolType, zoom: Float) =
            ToolSize.diameter(tool, 6f, PenNibStyle.FOUNTAIN, PencilGrade.HB, 18f, 24f, zoom)
        assertEquals(48f, size(ToolType.ERASER, 3f), .001f)
        assertEquals(18f, size(ToolType.PEN, 3f), .001f)
        assertEquals(9f, size(ToolType.HIGHLIGHTER, .5f), .001f)
        assertNotEquals(size(ToolType.PENCIL, 2f), size(ToolType.PEN, 2f))
    }

    @Test fun graphSerialization() {
        val card = GraphCard(x=1f, y=2f, expressions=listOf("x+1"), xMin=-9.0, markers=listOf(-1.0 to 0.0))
        val doc = NotebookDoc()
        doc.currentPage().graphs.add(card)
        val json = NotebookJson.toJson(doc)
        assertEquals(card, NotebookJson.fromJson(json).currentPage().graphs.single())
        json.getJSONArray("pages").getJSONObject(0).getJSONArray("graphs").getJSONObject(0).remove("markers")
        assertEquals(card.copy(markers=emptyList()), NotebookJson.fromJson(json).currentPage().graphs.single())
    }
}
