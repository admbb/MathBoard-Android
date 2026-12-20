package com.mathboard.nativeapp.math

import org.junit.Assert.*
import org.junit.Test

class TeachingCalcTests {
    @Test
    fun primary() {
        val r = TeachingCalcEngine.calculate("3÷4+5÷6", 0)
        assertEquals("19/12", r.reference)
        assertTrue(r.forms.contains("1\\frac{7}{12}"))
        assertTrue(r.board(true).contains("\\frac{9}{12}"))
        assertEquals("6…1", TeachingCalcEngine.calculate("25÷R4", 0).answer)
        assertEquals("6", TeachingCalcEngine.calculate("GCD(12,18,30)").answer)
        assertEquals("36", TeachingCalcEngine.calculate("LCM(12,18)").answer)
        assertTrue(TeachingCalcEngine.calculate("factor(72)").answer.contains("3"))
        assertEquals(
            Rational.parse("35.41"),
            Rational.parse(TeachingCalcEngine.calculate("35°24'36\"").reference!!),
        )
    }

    @Test
    fun equations() {
        assertEquals("7", EquationSolverEngine.solve(3, listOf("2(x-3)=x+1")).reference)
        assertEquals(
            "-11",
            EquationSolverEngine.solve(3, listOf("\\frac{x-1}{2}-\\frac{2x+1}{3}=1")).reference,
        )
        fun pair(c: String) = EquationSolverEngine.solve(1, listOf("1", "2", "3", "2", "4", c))
        assertEquals("无解", pair("7").answer)
        assertEquals("无穷多解", pair("6").answer)
        assertEquals("无实根", EquationSolverEngine.solve(2, listOf("1", "0", "1"), false).answer)
        assertTrue(EquationSolverEngine.solve(2, listOf("1", "0", "1")).answer.contains('i'))
        val v = EquationSolverEngine.coefficients("\\begin{cases}2x+3y&=8\\\\3x-2y&=5\\end{cases}")
        assertTrue(EquationSolverEngine.solve(1, v).answer.contains("\\frac{31}{13}"))
    }

    @Test
    fun generation() {
        repeat(30) {
            for (i in 0..3) {
                val lesson = EquationSolverEngine.solve(i, EquationSolverEngine.random(i))
                assertFalse(lesson.answer.contains("无"))
                assertFalse(lesson.answer.contains("sqrt"))
            }
            assertTrue(
                Rational.parse(
                        TeachingCalcEngine.calculate(TeachingCalcEngine.fractionQuestion())
                            .reference!!
                    )
                    .denominator
                    .toInt() <= 12
            )
        }
    }

    @Test
    fun calc() {
        val lesson =
            TeachingCalcEngine.calculate(
                "3x^2-2xy+y^2",
                2,
                mapOf(1 to "1/2"),
                mapOf("x" to "#1", "y" to "-1"),
            )
        assertEquals("11/4", lesson.reference)
        assertEquals("1", TeachingCalcEngine.calculate("#1*3", 1, mapOf(1 to "1/3")).answer)
        assertTrue(TeachingCalcEngine.calculate("sqrt(72)").answer.contains("sqrt"))
        assertTrue(TeachingCalcEngine.calculate("1/(sqrt(6)+sqrt(2))").answer.endsWith("{4}"))
        assertTrue(TeachingCalcEngine.calculate("(√6-√2)/4?=1/(√6+√2)").verified!!)
        assertTrue(TeachingCalcEngine.calculate("(x+1)^2?=x^2+2x+1").verified!!)
        assertFalse(TeachingCalcEngine.calculate("x+1?=x-1").verified!!)
    }

    @Test
    fun matrix() {
        for (n in 2..4) {
            val a = List(n) { i -> List(n) { j -> Rational(if (i == j) 2 else 1) } }
            assertEquals(Rational(n + 1), ExactMatrixEngine.det(a))
            val answer = ExactMatrixEngine.solve(a, "A⁻¹")
            assertTrue(answer.steps.isNotEmpty())
            val b =
                List(n) { i -> List(n) { j -> Rational(if (i == j) n else -1) / Rational(n + 1) } }
            assertEquals(ExactMatrixEngine.tex(b), answer.answer)
            assertEquals(
                ExactMatrixEngine.solve(a, "RREF").answer,
                ExactMatrixEngine.solve(a, "A×B", b).answer,
            )
        }
    }

    @Test
    fun latexAndReferences() {
        assertEquals("19/12", TeachingCalcEngine.calculate("\\frac{3}{4}+\\frac{5}{6}").reference)
        assertEquals(
            "72",
            TeachingCalcEngine.calculate("#1^2", 1, mapOf(1 to "sqrt(72)")).reference,
        )
        assertEquals("\\frac{\\sqrt{3}}{2}", TeachingCalcEngine.calculate("sin(π/3)", 2).answer)
        assertEquals("2", TeachingCalcEngine.calculate("#1*#1", 1, mapOf(1 to "sqrt(2)")).answer)
        assertTrue(CalcLatexFormatter.tex("3÷4+5÷6").contains("\\frac{3}{4}"))
        assertTrue(CalcLatexFormatter.tex("3÷").endsWith("÷"))
        assertTrue(runCatching { TeachingCalcEngine.calculate("#99") }.isFailure)
    }

    @Test
    fun calculus() {
        assertEquals(2.0, HighSchoolCalcModule.run("∫", "sin(x),0,π").answer.toDouble(), 1e-6)
        assertTrue(HighSchoolCalcModule.run("d/dx", "x^3").answer.contains('x'))
    }

    @Test
    fun advanced() {
        fun run(k: String) = HighSchoolCalcModule.run(k, HighSchoolCalcModule.presets.getValue(k))
        assertEquals("385", run("∑").answer)
        assertEquals("720", run("∏").answer)
        assertEquals(0.975, run("Φ").answer.toDouble(), .001)
        assertEquals(1.0, run("lim").answer.toDouble(), .001)
        assertEquals("11", run("点积").answer)
        assertEquals("-5+10i", run("复数×").answer)
        assertTrue(run("回归").answer.startsWith("y="))
        assertTrue(run("泰勒").answer.contains("\\frac{1}{6}"))
        assertEquals("15/128", run("二项概率").reference)
    }
}
