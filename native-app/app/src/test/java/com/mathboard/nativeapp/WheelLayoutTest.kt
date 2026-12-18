package com.mathboard.nativeapp

import com.mathboard.nativeapp.ui.gemini.WheelLayout
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.abs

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
        assertTrue(WheelLayout.quickNeedsList(343f))
        assertFalse(WheelLayout.quickNeedsList(344f))
    }

    @Test fun targetsStayInsideDiscAndClearEachOther() {
        for (r in 172..210) {
            val points = (0..10).map { WheelLayout.quickPoint(it, r.toFloat()) }
            points.forEachIndexed { i, p ->
                assertTrue(p.x >= 22 && hypot(p.x + 22, abs(p.y) + 22) <= r)
                assertTrue(p.x >= 66 || abs(p.y) >= 50)
                points.take(i).forEach { q ->
                    assertTrue(abs(p.x-q.x) >= 44 || abs(p.y-q.y) >= 44)
                }
            }
        }
    }
}
