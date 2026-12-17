package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.InkEraser
import com.mathboard.nativeapp.canvas.outlines
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.ui.gemini.ToolPresets
import com.mathboard.nativeapp.ui.gemini.dockKey
import org.junit.Assert.*
import org.junit.Test

class ToolDockTest {
    @Test fun fiveIncreasingSizes() {
        for (sizes in listOf(ToolPresets.ink, ToolPresets.pencil, ToolPresets.marker,
            ToolPresets.eraser, ToolPresets.laser)) {
            assertEquals(5, sizes.size)
            assertTrue(sizes.zipWithNext().all { (a, b) -> a > 0 && a < b })
        }
    }

    @Test fun geometryHasOneAnchorAndSurvivesClearing() {
        assertEquals(setOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER),
            ToolType.entries.filter { it.isHandwriting }.toSet())
        for (tool in ToolType.entries) {
            if (tool.isGeometry) {
                assertEquals(ToolType.ARROW, tool.dockKey)
                assertFalse(tool.isHandwriting)
            } else assertEquals(tool, tool.dockKey)
        }
    }

    @Test fun doubleArrowHasSelectableStartWings() {
        val arrow = InkStroke(tool = ToolType.ARROW, color = 0, width = 4f,
            points = mutableListOf(StrokePoint(0f,0f), StrokePoint(100f,0f)))
        val both = arrow.copy(doubleArrow = true)
        assertEquals(3, both.outlines().size)
        val wing = both.outlines().last().first()
        val tip = InkEraser(wing.x, wing.y, 2f)
        assertNull(tip.erase(arrow, EraserMode.STROKE))
        assertEquals(emptyList<InkStroke>(), tip.erase(both, EraserMode.STROKE))
    }
}
