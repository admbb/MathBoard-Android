package com.mathboard.nativeapp.math

import com.mathboard.nativeapp.network.LocalFormulaOcrEngine
import com.mathboard.nativeapp.network.OnlineOcrClient
import org.junit.Assert.assertEquals
import org.junit.Test

class LatexNormalizerTest {
    private fun checkBoth(raw: String, expected: String) {
        assertEquals(expected, LatexNormalizer.normalize(raw))
        assertEquals(expected, LocalFormulaOcrEngine.cleanDecodedLatex(raw))
        assertEquals(expected, OnlineOcrClient.cleanLatex(raw))
        assertEquals(expected, LatexNormalizer.normalize(expected))
    }

    @Test fun delimiters() {
        checkBoth("\\left（ x + 1 \\right）", "\\left( x + 1 \\right)")
        checkBoth("\\left ( \\frac{1}{2} \\right )", "\\left( \\frac{1}{2} \\right)")
        checkBoth("\\left【 a，b \\right】", "\\left[ a,b \\right]")
        checkBoth("\\left . \\frac{dy}{dx} \\right |_{x=0}", "\\left.\\frac{dy}{dx}\\right|_{x=0}")
        checkBoth("\\Biggl \\langle x \\Biggr \\rangle", "\\Biggl\\langle x \\Biggr\\rangle")
        checkBoth("\\leftarrow \\bigcup \\rightleftharpoons", "\\leftarrow \\bigcup \\rightleftharpoons")
    }

    @Test fun wrappers() {
        checkBoth("```latex\n$$（1＋2）$$\n```", "(1+2)")
        checkBoth("```\n\\[ x ＝  3 \\]\n```", "x = 3")
        checkBoth("\\(x\\)", "x")
        checkBoth("\$x\$", "x")
        checkBoth("\$x", "\$x")
        checkBoth("\$x\$ + \$y\$", "\$x\$ + \$y\$")
    }

    @Test fun preserveText() {
        checkBoth("x×2≤4，\\text{若（中文，{常量}）}；y÷3", "x\\times 2\\leq 4,\\text{若（中文，{常量}）};y\\div 3")
    }

    @Test fun nestedRowsAndBraces() {
        val matrix = "\\begin{pmatrix}1&2\\\\3&4\\end{pmatrix}"
        val cases = "\\begin{cases}x & x>0\\\\$matrix & x<0\\end{cases}"
        checkBoth(cases.replace("begin{","begin {").replace("end{","end  {"), cases)
        val group = "{a\\\\b}"
        assertEquals(listOf(cases, group, "c"), LatexNormalizer.splitTopLevelLines("$cases\\\\$group\\\\c"))
        assertEquals(listOf("\\{a","b\\}"), LatexNormalizer.splitTopLevelLines("\\{a\\\\b\\}"))
    }
}
