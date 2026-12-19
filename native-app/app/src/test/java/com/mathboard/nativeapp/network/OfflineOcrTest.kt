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
}
