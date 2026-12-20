package com.mathboard.nativeapp.math

object CalcLatexFormatter {
    fun clean(raw: String): String {
        require(raw.length <= 1024) { "表达式过长" }
        var s =
            raw.trim()
                .trim('$')
                .replace(Regex("""\\(?:left|right|,|quad)"""), "")
                .replace("\\times", "*")
                .replace("\\cdot", "*")
                .replace("\\div", "/")
                .replace("\\pi", "π")
                .replace("×", "*")
                .replace("÷", "/")
                .replace("−", "-")
                .replace("\\dfrac", "\\frac")
                .replace("²", "^2")
                .replace("³", "^3")
                .replace(Regex("""\\(sin|cos|tan|ln)"""), "$1")
                .replace(Regex("\\s+"), "")
        repeat(16) {
            val next =
                s.replace(Regex("""\\frac\{([^{}]+)\}\{([^{}]+)\}"""), "(($1)/($2))")
                    .replace(Regex("""\\sqrt\{([^{}]+)\}"""), "sqrt($1)")
                    .replace(Regex("""\^\{([^{}]+)\}"""), "^($1)")
            if (next == s) return s
            s = next
        }
        return s
    }

    fun tex(raw: String): String {
        if (raw.contains("\\begin") || raw.contains("\\frac")) return raw
        return raw.replace(Regex("""(\d+)[/÷](\d+)""")) {
                "\\frac{${it.groupValues[1]}}{${it.groupValues[2]}}"
            }
            .replace(Regex("""sqrt\(([^()]+)\)|√(\d+)""")) {
                "\\sqrt{${it.groupValues[1]+it.groupValues[2]}}"
            }
            .replace(Regex("""\^(-?\d+)"""), "^{$1}")
            .replace("?=", "\\stackrel{?}{=}")
            .replace("*", "×")
            .replace("···", "…")
            .replace("÷R", "÷")
    }
}
