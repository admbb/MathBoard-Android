package com.mathboard.nativeapp.math

import org.junit.Assert.*
import org.junit.Test

class ScientificCalcEngineTest {
    private val calc = ScientificCalcEngine

    @Test
    fun fractions() {
        val r = calc.evaluate("3/4 + 5/6")
        assertEquals("19/12", r.exactDisplay)
        assertEquals("≈ 1.5833", r.approxDisplay)
        assertEquals(
            "\\frac{3}{4} + \\frac{5}{6} = \\frac{19}{12}",
            calc.formatToLatex("3/4 + 5/6", r),
        )
        assertEquals("1", calc.evaluate("Ans-7/12", ans = r).exactDisplay)
        assertEquals("-1/2", Rational.parse("2/-4").toString())
        assertEquals("1/3", calc.fraction(1.0 / 3).toString())
        assertEquals("11/20", calc.evaluate("0.3+2^-2").exactDisplay)
    }

    @Test
    fun functions() {
        for ((s, expected) in
            mapOf(
                "√72" to "6√2",
                "sqrt(18)" to "3√2",
                "C(6,2)" to "15",
                "A(6,2)" to "30",
                "gcd(18,12)" to "6",
                "lcm(18,12)" to "36",
                "factor(360)" to "2³ × 3² × 5",
                "6!" to "720",
                "sin(30)" to "0.5",
                "asin(1)" to "90",
                "2^3^2" to "512",
            )) assertEquals(s, expected, calc.evaluate(s).exactDisplay)
        assertEquals("1", calc.evaluate("sin(π/2)", AngleUnit.RAD).exactDisplay)
    }

    @Test
    fun equations() {
        assertTrue(calc.quadratic(listOf("1", "0", "1")).latex.contains("\\pm i"))
        assertTrue(calc.quadratic(listOf("1", "0", "-72")).latex.contains("6\\sqrt{2}"))
        fun solve(s: String) = calc.linear(s.split(" "), 2).rows.first().second
        assertEquals("无解", solve("1 1 1 2 2 3"))
        assertEquals("无穷多解", solve("1 1 1 2 2 2"))
        assertEquals("唯一解", solve("1 0 1 0 1 2"))
        assertEquals("1/2", calc.linear("0 0 2 1 0 1 0 2 1 0 0 3".split(" "), 3).rows.last().second)
    }

    @Test
    fun data() {
        val rows = calc.statistics("1, 2\n3").rows.toMap()
        assertEquals("1", rows["样本方差"])
        assertTrue(rows["总体方差"]!!.startsWith("2/3"))
        assertEquals(11, calc.table("x^2", "0", "1", "0.1").rows.size)
        assertEquals("4", calc.table("x^2", "3", "2", "-1").rows.last().second)
    }

    @Test
    fun boundariesAndOutput() {
        assertEquals("1/2", calc.evaluate("sqrt(1/4)").exactDisplay)
        assertEquals("0", calc.evaluate("cos(90)").exactDisplay)
        assertEquals("\\sqrt{72} = 6\\sqrt{2}", calc.evaluate("sqrt(72)").latex)
        assertEquals(375, calc.evaluate("200!").exactDisplay.length)
        assertNull(calc.fraction(Math.PI))
        assertEquals(200, calc.table("x", "0", "199", "1").rows.size)
        assertFalse(calc.table("x", "0", "199", "1").latex.contains("11&11"))
        assertEquals("未定义", calc.table("1/x", "0", "0", "1").rows.first().second)
        assertEquals("2", calc.statistics("1,2,2,3").rows.toMap()["众数"])
    }

    @Test
    fun limits() {
        for (s in
            listOf(
                "1/0",
                "201!",
                "factor(1000000000001)",
                "tan(90)",
                "2^9999999",
                "sqrt(-1)",
                "(".repeat(180),
            )) assertTrue(s, runCatching { calc.evaluate(s) }.isFailure)
        for (step in listOf("0", "-1", "0.001")) assertTrue(
            runCatching { calc.table("x", "0", "1", step) }.isFailure
        )
        assertTrue(runCatching { calc.statistics("") }.isFailure)
    }
}
