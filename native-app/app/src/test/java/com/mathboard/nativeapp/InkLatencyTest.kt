package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.*
import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Test

class InkLatencyTest {
    private fun pen() = InkStroke(tool=ToolType.PEN, color=1, width=2f)

    @Test fun frontWorkScalesWithNewSamplesOnly() {
        val stroke = pen()
        var segments = 0
        repeat(2000) { n ->
            stroke.points.add(StrokePoint(n.toFloat(),2f))
            val part = frontSegment(stroke,n)
            assertEquals(if(n==0) 1 else 2,part.points.size)
            assertEquals(stroke.points.last(),part.points.last())
            segments += part.points.size - 1
            part.points.clear()
            assertEquals(n+1,stroke.points.size)
        }
        assertEquals(1999,segments)
    }

    @Test fun appendAndPageEditUndoInOrder() {
        val old = pen()
        val added = pen()
        val page = NotePage(strokes=mutableListOf(old,added))
        val undoInk = PageEdit.RemoveStroke(added.id)
        val beforeErase = PageEdit.Snapshot(snapshotPage(page))
        page.strokes.clear()
        val redoErase = beforeErase.applyTo(page)
        val redoInk = undoInk.applyTo(page)
        assertEquals(listOf(old),page.strokes)
        redoInk.applyTo(page)
        assertEquals(listOf(old,added),page.strokes)
        redoErase.applyTo(page)
        assertTrue(page.strokes.isEmpty())
    }
}
