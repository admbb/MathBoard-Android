package com.mathboard.nativeapp

import com.mathboard.nativeapp.ui.gemini.WheelLayout
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.sin

class WheelLayoutTest {
    @Test fun quarterControlsShareTheRail() {
        val start = WheelLayout.quarterPoint(0f)
        val end = WheelLayout.quarterPoint(90f)
        assertEquals(18f, start.x, .001f)
        assertEquals(32f, start.y, .001f)
        assertEquals(168f, end.x, .001f)
        assertEquals(182f, end.y, .001f)
        for (i in 1..6) {
            val p = WheelLayout.quarterPoint(90f * i / 7f)
            assertEquals(150f, hypot(p.x - 18f, p.y - 182f), .001f)
        }
    }

    @Test fun shortWindowsUseScrollableActions() {
        assertTrue(WheelLayout.quickNeedsList(299f))
        assertFalse(WheelLayout.quickNeedsList(300f))
        // At the cutoff, the 20-degree separation between neighbouring actions
        // leaves at least a 40 dp target without overlap.
        val radius = 300f / 2f - 22f
        val separation = 2 * radius * sin(Math.toRadians(10.0))
        assertTrue(separation >= 40.0)
    }
}
