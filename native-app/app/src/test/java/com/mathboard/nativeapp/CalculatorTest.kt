package com.mathboard.nativeapp

import com.mathboard.nativeapp.ui.gemini.calculateArithmetic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class CalculatorTest {
    @Test fun arithmeticAndErrors() {
        assertEquals("14", calculateArithmetic("2*(3+4)"))
        assertEquals("0.5", calculateArithmetic("1/2"))
        assertThrows(IllegalArgumentException::class.java) { calculateArithmetic("1/0") }
        assertThrows(IllegalArgumentException::class.java) { calculateArithmetic("x+1") }
        assertThrows(IllegalArgumentException::class.java) { calculateArithmetic("2+") }
    }
}
