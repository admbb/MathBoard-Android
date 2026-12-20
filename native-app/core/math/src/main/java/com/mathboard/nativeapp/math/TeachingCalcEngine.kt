package com.mathboard.nativeapp.math

import java.math.BigInteger
import kotlin.math.*

data class Lesson(
    val lhs: String,
    val answer: String,
    val secondary: String = "",
    val steps: List<String> = emptyList(),
    val reference: String? = null,
    val forms: List<String> = emptyList(),
    val verified: Boolean? = null,
    val relation: String = "=",
) {
    fun board(expanded: Boolean, index: Int = 0): String =
        (listOf(lhs) +
                (if (expanded) steps else emptyList()) +
                listOf(
                    (forms.getOrNull(index) ?: answer).let {
                        if (it.startsWith("≈")) it else relation + it
                    }
                ))
            .let { if (it.size == 2) it.joinToString("") else it.joinToString("\\\\") }
}

object TeachingCalcEngine {
    private val ref = Regex("#(\\d+)")

    fun expand(src: String, history: Map<Int, String>): String {
        require(src.length <= 512)
        return src.replace(ref) {
                "(" + requireNotNull(history[it.groupValues[1].toInt()]) { "历史引用已失效" } + ")"
            }
            .also { require(it.length <= 512) { "引用过长" } }
    }

    fun fractionQuestion(): String {
        val d = (2..6).random()
        return "${(1 until d).random()}/$d+1/${2*d}"
    }

    fun calculate(
        raw: String,
        stage: Int = 1,
        history: Map<Int, String> = emptyMap(),
        args: Map<String, String> = emptyMap(),
        unit: AngleUnit = if (stage < 2) AngleUnit.DEG else AngleUnit.RAD,
    ): Lesson {
        val expanded = expand(raw, history)
        if ("?=" in expanded) return CalcEvalAndVerifyModule.verify(expanded, unit)
        if ('=' in expanded) return EquationSolverEngine.solve(3, listOf(expanded), stage >= 2)
        val s =
            CalcEvalAndVerifyModule.substitute(
                expanded,
                args.mapValues { expand(it.value, history) },
            )
        val steps = mutableListOf<String>()
        val forms = mutableListOf<String>()
        Regex("""(\d+)÷R(\d+)""").matchEntire(s)?.let {
            val (a, b) = it.destructured
            require(b.toBigInteger() > BigInteger.ZERO) { "除数不能为零" }
            val (q, r) = a.toBigInteger().divideAndRemainder(b.toBigInteger())
            forms.add("$q…$r")
            steps.add("$b×$q+$r=$a")
        }
        Regex("""(\d+)°(\d+)['′](\d+(?:\.\d+)?)["″]""").matchEntire(s)?.let {
            val (a, b, c) = it.destructured
            require(b.toDouble() < 60 && c.toDouble() < 60) { "分、秒须小于 60" }
            return calculate("$a+$b/60+$c/3600", stage).copy(lhs = s)
        }
        if (s.endsWith("°")) {
            val d = ScientificCalcEngine.evaluate(s.dropLast(1)).value
            require(abs(d) < 1e8)
            val t = (abs(d) * 3600000).roundToLong()
            return Lesson(
                s,
                "${if(d<0)"−" else ""}${t/3600000}°${t/60000%60}′${t%60000/1000.0}″",
                approx(d),
                reference = d.toBigDecimal().toPlainString(),
            )
        }
        val expr = CalcLatexFormatter.clean(s.replace("÷R", "/"))
        Regex("""(gcd|lcm)\((\d+(?:,\d+)+)\)""", RegexOption.IGNORE_CASE).matchEntire(expr)?.let {
            val nums = it.groupValues[2].split(',').map(String::toBigInteger)
            require(nums.all { v -> v.signum() > 0 }) { "请输入正整数" }
            val g = nums.reduce(BigInteger::gcd)
            val value =
                if (it.groupValues[1].equals("gcd", true)) g
                else nums.reduce { a, b -> a / a.gcd(b) * b }
            var remaining = nums
            var divisor = 2
            while (divisor <= 1000 && steps.size < 12) {
                val p = divisor.toBigInteger()
                val hits = remaining.count { v -> v % p == BigInteger.ZERO }
                if (
                    hits == remaining.size || (!it.groupValues[1].equals("gcd", true) && hits >= 2)
                ) {
                    steps.add("$divisor | " + remaining.joinToString(", "))
                    remaining = remaining.map { v -> if (v % p == BigInteger.ZERO) v / p else v }
                } else divisor++
            }
            steps.add(remaining.joinToString(", "))
            return Lesson(expr, value.toString(), steps = steps, reference = value.toString())
        }
        Regex("""(\d+)/(\d+)([+-])(\d+)/(\d+)""").matchEntire(expr)?.let {
            val (a, b, op, c, d) = it.destructured
            val x = b.toBigInteger()
            val y = d.toBigInteger()
            require(x.signum() * y.signum() > 0) { "分母不能为零" }
            val l = x / x.gcd(y) * y
            steps.add("LCM($x,$y)=$l")
            steps.add(
                "\\frac{${a.toBigInteger()*(l/x)}}{$l}$op\\frac{${c.toBigInteger()*(l/y)}}{$l}"
            )
        }
        val v = ScientificCalcEngine.evaluate(expr, unit)
        val root = Regex("""sqrt\((\d+)\)""")
        val square = Regex("""\(*sqrt\((\d+)\)\)*\^2""").matchEntire(expr)
        if (square != null) {
            val n = Rational.parse(square.groupValues[1])
            return Lesson(CalcLatexFormatter.tex(expr), n.tex(), reference = n.toString())
        }
        val product = Regex("""\(*sqrt\((\d+)\)\)*\*\(*sqrt\((\d+)\)\)*""").matchEntire(expr)
        if (product != null && expr.count { it == '(' } == expr.count { it == ')' }) {
            val n = product.groupValues[1].toBigInteger() * product.groupValues[2].toBigInteger()
            val result = ScientificCalcEngine.evaluate("sqrt($n)", unit)
            return Lesson(
                CalcLatexFormatter.tex(expr),
                result.answerTex,
                result.approxDisplay,
                listOf("\\sqrt{$n}"),
                result.rational?.toString() ?: "sqrt($n)",
                listOf(result.answerTex, "≈" + approx(v.value)),
            )
        }
        val q = v.rational
        var exact = v.answerTex
        var lhs = v.latex.substringBeforeLast(" = ").substringBeforeLast(" \\approx ")
        Regex("""1/\(sqrt\((\d+)\)([+-])sqrt\((\d+)\)\)""").matchEntire(expr)?.let {
            val (a, op, b) = it.destructured
            val diff = a.toBigInteger() - b.toBigInteger()
            require(diff.signum() != 0 || op == "+")
            if (diff.signum() != 0) {
                val conjugate = "\\sqrt{$a}" + (if (op == "+") "−" else "+") + "\\sqrt{$b}"
                steps.add("×\\frac{$conjugate}{$conjugate}")
                exact = "\\frac{$conjugate}{$diff}"
            }
        }
        if (unit == AngleUnit.RAD) {
            Regex("""(sin|cos|tan)\((?:π|pi)/([2346])\)""").matchEntire(expr)?.let {
                val i = it.groupValues[2].toInt()
                val key =
                    if (it.groupValues[1] == "cos")
                        when (i) {
                            2 -> 0
                            3 -> 6
                            6 -> 3
                            else -> 4
                        }
                    else i
                exact =
                    if (it.groupValues[1] == "tan")
                        when (i) {
                            3 -> "\\sqrt{3}"
                            4 -> "1"
                            6 -> "\\frac{\\sqrt{3}}{3}"
                            else -> error("正切未定义")
                        }
                    else
                        when (key) {
                            0 -> "0"
                            2 -> "1"
                            3 -> "\\frac{\\sqrt{3}}{2}"
                            4 -> "\\frac{\\sqrt{2}}{2}"
                            else -> "\\frac{1}{2}"
                        }
            }
        }
        if (expr.startsWith("factor(")) {
            lhs = expr.drop(7).dropLast(1)
            steps.add("$lhs=$exact")
        }
        if (
            'π' in expr &&
                expr.matches(Regex("""[π\d+*/.()\-]+""")) &&
                expr.count { it == 'π' } == 1 &&
                expr.matches(Regex("""(\d+\*)?π(/\d+)?"""))
        )
            exact = CalcLatexFormatter.tex(expr)
        forms.add(exact)
        if (q != null && stage == 0 && !q.integer && q.numerator.abs() > q.denominator)
            forms.add(
                "${q.numerator/q.denominator}\\frac{${q.numerator.abs()%q.denominator}}{${q.denominator}}"
            )
        if (v.value.isFinite()) {
            forms.add("≈" + approx(v.value))
            if (stage == 0) forms.add("≈" + approx(v.value * 100) + "%")
            if (stage == 1)
                forms.add(
                    "%.5e".format(java.util.Locale.ROOT, v.value).replace(Regex("e([+-]?\\d+)")) {
                        "×10^{${it.groupValues[1].toInt()}}"
                    }
                )
        }
        root.matchEntire(expr)?.let {
            val n = it.groupValues[1].toBigInteger()
            val inside =
                Regex("""\\sqrt\{(\d+)\}""").find(exact)?.groupValues?.get(1)?.toBigInteger()
                    ?: BigInteger.ONE
            if (n > inside) steps.add("\\sqrt{${n/inside}×$inside}=" + exact)
        }
        val params = args.entries.joinToString(", ") { "${it.key}=${it.value}" }
        if (params.isNotEmpty()) steps.add(0, params)
        return Lesson(
            lhs,
            forms.first(),
            v.approxDisplay,
            steps,
            q?.toString() ?: expr,
            forms.distinct(),
            relation =
                if (q == null && exact == v.exactDisplay && v.latex.contains("\\approx")) "≈"
                else "=",
        )
    }
}
