package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.ToolType
import org.junit.Assert.assertEquals
import org.junit.Test

class JetpackInkRoutingTest {
    @Test fun onlyHandwritingUsesWetInk() {
        assertEquals(setOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER),
            ToolType.entries.filter(JetpackInkBrushMapper::supports).toSet())
    }
}
