package com.mathboard.nativeapp.network

import org.junit.Assert.*
import org.junit.Test

class OfflineOcrTest {
    @Test fun grid() {
        val expected = "| A | B |\n| --- | --- |\n| 1 | 2 |"
        assertEquals(expected, markdownTable("<fcel>A<fcel>B<nl><fcel>1<fcel>2<nl>"))
        assertEquals(expected, markdownTable("<tr><th>A</th><th>B</th></tr><tr><td>1</td><td>2</td></tr>"))
        assertEquals(expected, markdownTable(expected))
    }

    @Test fun sparseCells() {
        assertEquals("| a |  |\n| --- | --- |\n| b | c |",
            markdownTable("<fcel>a<ecel><nl><fcel>b<fcel>c<nl>"))
    }

    @Test
    fun pix2TextByteLevelDecodeAndLoopGuard() {
        val raw = "\\frac{1}{2}Ġ+Ġx^2Ċ=Ġ0"
        val decoded = LocalFormulaOcrEngine.byteLevelDecode(raw)
        assertEquals("\\frac{1}{2} + x^2\n= 0", decoded)

        assertEquals(
            "\\int_0^1 x^2 dx",
            LocalFormulaOcrEngine.cleanDecodedLatex("  \$\$  \\int_0^1   x^2 dx  \$\$ ")
        )

        val nonLoop = listOf(2L, 10L, 20L, 30L, 40L, 50L, 60L, 70L, 80L, 90L, 100L, 110L, 120L, 130L, 140L)
        assertFalse(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(nonLoop))

        val singleLoop = listOf(2L, 10L, 20L, 30L, 40L) + List(10) { 99L }
        assertTrue(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(singleLoop))

        val pairLoop = listOf(2L, 10L, 20L, 30L, 40L, 50L, 60L) + listOf(7L, 8L, 7L, 8L, 7L, 8L, 7L, 8L)
        assertTrue(LocalFormulaOcrEngine.hasTrailingRepetitionLoop(pairLoop))
    }

}
