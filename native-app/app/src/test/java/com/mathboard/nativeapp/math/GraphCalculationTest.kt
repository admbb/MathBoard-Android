package com.mathboard.nativeapp.math

import org.junit.Assert.*
import org.junit.Test

class GraphCalculationTest {
    @Test fun multiCurveAndEquation() {
        assertEquals(listOf("x²", "cos(x)", "(x+1)-(2)"),
            GraphCalculation.expressions("y＝x²， g(x)=cos(x)；x+1=2"))
        for (invalid in listOf("", ",", "x,", "x==1", "x,1,2,3,4,5,6")) {
            assertTrue(runCatching { GraphCalculation.expressions(invalid) }.isFailure)
        }
    }

    @Test fun rangeChecks() {
        assertTrue(runCatching { GraphCalculation.bounds(listOf("1")) }.exceptionOrNull() is IllegalArgumentException)
        for (invalid in listOf("NaN", "3", "a", "Infinity", "-1E100")) {
            assertTrue(runCatching { GraphCalculation.bounds(listOf(invalid, "2", "-5", "5")) }.isFailure)
        }
        assertEquals(-2.0, GraphCalculation.bounds(listOf("-2", "2", "-5", "5")).first(), 0.0)
    }
    @Test fun viewportZoomKeepsFocusAndPanShiftsRange() {
        val card = com.mathboard.nativeapp.model.GraphCard(x=0f, y=0f, expressions=listOf("x"),
            xMin=-10.0, xMax=10.0, yMin=-5.0, yMax=5.0)
        val zoom = GraphCalculation.transform(card, 0.25, 0.5, 0.0, 0.0, 2.0)
        assertEquals(-7.5, zoom.xMin, 1e-9)
        assertEquals(2.5, zoom.xMax, 1e-9)
        val pan = GraphCalculation.transform(card, 0.5, 0.5, 0.1, 0.0, 1.0)
        assertEquals(-12.0, pan.xMin, 1e-9)
        assertEquals(card, GraphCalculation.transform(card, 0.5, 0.5, 0.0, 0.0, Double.NaN))
    }
}
