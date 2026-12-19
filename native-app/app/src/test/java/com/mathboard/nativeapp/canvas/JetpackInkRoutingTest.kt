package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Test

class JetpackInkRoutingTest {
    @Test fun onlyPenAndHighlighterUseInk() {
        assertEquals(setOf(ToolType.PEN, ToolType.HIGHLIGHTER),
            ToolType.entries.filter(JetpackInkBrushMapper::supports).toSet())
    }
}
