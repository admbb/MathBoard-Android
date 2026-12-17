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
        for (invalid in listOf("NaN", "3", "a", "Infinity", "-1E100")) {
            assertTrue(runCatching { GraphCalculation.bounds(listOf(invalid, "2", "-5", "5")) }.isFailure)
        }
        assertEquals(-2.0, GraphCalculation.bounds(listOf("-2", "2", "-5", "5")).first(), 0.0)
    }
}
