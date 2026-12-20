package com.mathboard.nativeapp.math

import java.math.BigDecimal
import java.math.BigInteger
import java.math.MathContext
import kotlin.math.*

class Rational(n: BigInteger, d: BigInteger = BigInteger.ONE) : Comparable<Rational> {
    constructor(n: Int) : this(n.toBigInteger())

    val numerator: BigInteger
    val denominator: BigInteger

    init {
        require(d.signum() != 0) { "除数不能为零" }
        val divisor = n.gcd(d) * d.signum().toBigInteger()
        numerator = n / divisor
        denominator = d / divisor
        require(max(numerator.bitLength(), denominator.bitLength()) <= 8192) { "结果过大" }
    }

    operator fun plus(b: Rational) =
        Rational(numerator * b.denominator + b.numerator * denominator, denominator * b.denominator)

    operator fun unaryMinus() = Rational(-numerator, denominator)

    operator fun minus(b: Rational) = this + -b

    operator fun times(b: Rational) = Rational(numerator * b.numerator, denominator * b.denominator)

    operator fun div(b: Rational) = Rational(numerator * b.denominator, denominator * b.numerator)

    override fun compareTo(other: Rational) =
        (numerator * other.denominator).compareTo(other.numerator * denominator)

    override fun equals(other: Any?) = other is Rational && compareTo(other) == 0

    override fun hashCode() = 31 * numerator.hashCode() + denominator.hashCode()

    val integer
        get() = denominator == BigInteger.ONE

    fun decimal() =
        numerator
            .toBigDecimal()
            .divide(denominator.toBigDecimal(), MathContext.DECIMAL64)
            .toDouble()

    override fun toString() = if (integer) "$numerator" else "$numerator/$denominator"

    fun tex() =
        if (integer) "$numerator"
        else
            (if (numerator.signum() < 0) "-" else "") +
                "\\frac{" +
                numerator.abs() +
                "}{$denominator}"

    companion object {
        fun parse(raw: String): Rational {
            val parts = raw.trim().replace('−', '-').split('/')
            require(parts.size in 1..2) { "请输入数字或分数" }
            fun number(s: String): Rational {
                require(
                    s.length <= 128 && s.trim().matches(Regex("[+-]?(?:\\d+\\.?\\d*|\\.\\d+)"))
                ) {
                    "请输入有效数字"
                }
                val v = BigDecimal(s.trim())
                return Rational(v.unscaledValue(), BigInteger.TEN.pow(v.scale()))
            }
            return if (parts.size == 1) number(parts[0]) else number(parts[0]) / number(parts[1])
        }
    }
}

enum class AngleUnit {
    DEG,
    RAD,
}

data class CalcResult(
    val exactDisplay: String,
    val approxDisplay: String,
    val latex: String,
    val rational: Rational?,
    val value: Double,
    val answerTex: String,
)

data class CalcReport(val rows: List<Pair<String, String>>, val latex: String)

object ScientificCalcEngine {
    private val zero = Rational(0)
    private val one = Rational(1)
    private val limit = BigInteger("1000000000000")

    private fun fmt(d: Double, digits: Int = 12): String {
        require(d.isFinite()) { "结果超出数值范围" }
        return BigDecimal.valueOf(d).round(MathContext(digits)).stripTrailingZeros().toPlainString()
    }

    private fun approx(q: Rational) = if (q.integer) "" else " ≈ " + fmt(q.decimal(), 5)

    fun fraction(x: Double): Rational? {
        if (!x.isFinite() || abs(x) > 1e12) return null
        var v = abs(x)
        var p = 0L
        var a = 1L
        var q = 1L
        var b = 0L
        repeat(32) {
            val n = floor(v).toLong()
            if (b > 0 && n > (10000 - q) / b) return null
            val next = n * a + p
            val den = n * b + q
            if (abs(next.toDouble() / den - abs(x)) <= 1e-10 && (next != 0L || x == 0.0))
                return Rational((if (x < 0) -next else next).toBigInteger(), den.toBigInteger())
            p = a
            a = next
            q = b
            b = den
            v = 1 / (v - n)
        }
        return null
    }

    private fun factors(n: BigInteger): Map<Long, Int> {
        require(n.signum() > 0 && n <= limit) { "请输入 1 到 10¹² 的整数" }
        var r = n.toLong()
        var k = 2L
        val out = linkedMapOf<Long, Int>()
        while (k * k <= r) {
            while (r % k == 0L) {
                out[k] = (out[k] ?: 0) + 1
                r /= k
            }
            k += if (k == 2L) 1 else 2
        }
        if (r > 1) out[r] = 1
        return out
    }

    // sqrt(q) = coefficient * sqrt(radicand)
    private fun radical(q: Rational): Pair<Rational, BigInteger> {
        require(q >= zero) { "实数开方不能为负" }
        val n = q.numerator * q.denominator
        if (n == BigInteger.ZERO) return zero to BigInteger.ONE
        var coefficient = BigInteger.ONE
        var radicand = BigInteger.ONE
        if (n > limit) {
            var root = BigInteger.ONE.shiftLeft((n.bitLength() + 1) / 2)
            while (true) {
                val next = (root + n / root).shiftRight(1)
                if (next >= root) break
                root = next
            }
            if (root * root == n) return Rational(root, q.denominator) to BigInteger.ONE
            return Rational(BigInteger.ONE, q.denominator) to n
        }
        for ((k, v) in factors(n)) {
            coefficient *= k.toBigInteger().pow(v / 2)
            if (v % 2 == 1) radicand *= k.toBigInteger()
        }
        return Rational(coefficient, q.denominator) to radicand
    }

    private fun rootText(
        c: Rational,
        n: BigInteger,
        tex: Boolean,
        imaginary: Boolean = false,
    ): String {
        val prefix =
            if (c == one && (imaginary || n != BigInteger.ONE)) "" else if (tex) c.tex() else "$c"
        return prefix +
            (if (n == BigInteger.ONE) "" else if (tex) "\\sqrt{$n}" else "√$n") +
            (if (imaginary) "i" else "")
    }

    private data class V(
        val tex: String,
        val q: Rational?,
        val d: Double = q!!.decimal(),
        val display: String? = null,
        val resultTex: String? = null,
    ) {
        init {
            require(q != null || d.isFinite()) { "请检查函数定义域或数值范围" }
        }

        fun integer(): BigInteger {
            require(q != null && q.integer) { "此处需要整数" }
            return q.numerator
        }
    }

    fun evaluate(
        expression: String,
        unit: AngleUnit = AngleUnit.DEG,
        ans: CalcResult? = null,
    ): CalcResult {
        require(expression.length <= 512) { "算式过长" }
        val v = Parser(expression, unit, ans).parse()
        val text = v.display ?: v.q?.toString() ?: fmt(v.d)
        val rhs = v.resultTex ?: v.q?.tex() ?: text
        val sign = if (v.q == null && v.display == null) " \\approx " else " = "
        val short = if (v.d.isFinite()) fmt(v.d, 5) else ""
        val decimal =
            if (short.isEmpty() || short == text || (v.q?.integer == true && v.display == null)) ""
            else "≈ $short"
        return CalcResult(text, decimal, v.tex + sign + rhs, v.q, v.d, rhs)
    }

    fun formatToLatex(expression: String, result: CalcResult): String {
        require(expression.isNotBlank())
        return result.latex
    }

    private class Parser(raw: String, val unit: AngleUnit, val ans: CalcResult?) {
        private val s = raw.replace('×', '*').replace('÷', '/').replace('−', '-').replace('，', ',')
        private var i = 0
        private var depth = 0

        private fun peek(): Char {
            while (i < s.length && s[i].isWhitespace()) i++
            return s.getOrNull(i) ?: '\u0000'
        }

        private fun take(c: Char): Boolean {
            if (peek() != c) return false
            i++
            return true
        }

        fun parse(): V {
            val v = sum()
            require(i == s.length) { "请检查第 " + (i + 1) + " 个字符" }
            return v
        }

        private fun sum(): V {
            var v = product()
            while (peek() in "+-") {
                val op = s[i++]
                val b = product()
                val t = v.tex + " $op " + b.tex
                v =
                    if (v.q != null && b.q != null) V(t, if (op == '+') v.q + b.q else v.q - b.q)
                    else V(t, null, if (op == '+') v.d + b.d else v.d - b.d)
            }
            return v
        }

        private fun product(): V {
            var v = unary()
            while (peek() in "*/") {
                val div = s[i++] == '/'
                val b = unary()
                require(!div || (b.q?.let { it != zero } ?: (b.d != 0.0))) { "除数不能为零" }
                val t =
                    if (div) "\\frac{" + v.tex + "}{" + b.tex + "}" else v.tex + " \\times " + b.tex
                v =
                    if (v.q != null && b.q != null) V(t, if (div) v.q / b.q else v.q * b.q)
                    else V(t, null, if (div) v.d / b.d else v.d * b.d)
            }
            return v
        }

        private fun unary(): V {
            require(++depth <= 40) { "括号或指数嵌套过深" }
            val out =
                when {
                    take('-') -> unary().let { V("-" + it.tex, it.q?.unaryMinus(), -it.d) }
                    take('+') -> unary()
                    else -> {
                        var a = atom()
                        while (take('!')) a =
                            V(a.tex + "!", permutation(a.integer(), a.integer(), false))
                        if (!take('^')) a
                        else {
                            val b = unary()
                            val t = a.tex + "^{" + b.tex + "}"
                            val q = a.q
                            if (q != null && b.q?.integer == true) {
                                require(b.integer().abs() <= 8192.toBigInteger()) { "指数过大" }
                                val exp = b.integer().toInt()
                                val n = abs(exp)
                                require(
                                    (max(q.numerator.bitLength(), q.denominator.bitLength()) - 1) *
                                        n <= 8192
                                ) {
                                    "结果过大"
                                }
                                val power = Rational(q.numerator.pow(n), q.denominator.pow(n))
                                V(t, if (exp < 0) one / power else power)
                            } else V(t, null, a.d.pow(b.d))
                        }
                    }
                }
            depth--
            return out
        }

        private fun permutation(n: BigInteger, r: BigInteger, choose: Boolean): Rational {
            require(n.signum() >= 0 && r.signum() >= 0 && r <= n && r <= 200.toBigInteger()) {
                "需要 0 ≤ r ≤ n，阶乘最多 200"
            }
            var a = BigInteger.ONE
            for (j in 0 until r.toInt()) {
                a *= n - j.toBigInteger()
                if (choose) a /= (j + 1).toBigInteger()
                require(a.bitLength() <= 8192) { "结果过大" }
            }
            return Rational(a)
        }

        private fun atom(): V {
            if (take('(')) {
                val a = sum()
                require(take(')')) { "请补齐右括号" }
                return a.copy(tex = "(" + a.tex + ")")
            }
            if (take('π')) return V("\\pi", null, PI)
            if (take('√')) {
                require(++depth <= 40) { "根式嵌套过深" }
                val result = function("sqrt", atom())
                depth--
                return result
            }
            val ch = peek()
            val start = i
            if (ch.isDigit() || ch == '.') {
                while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                val number = s.substring(start, i)
                return V(number, Rational.parse(number))
            }
            while (i < s.length && s[i].isLetter()) i++
            val name = s.substring(start, i).lowercase()
            when (name) {
                "ans" -> {
                    val a = requireNotNull(ans) { "暂无上次结果" }
                    return V(
                        "(" + a.answerTex + ")",
                        a.rational,
                        a.value,
                        if (a.exactDisplay.contains("√")) a.exactDisplay else null,
                        if (a.exactDisplay.contains("√")) a.answerTex else null,
                    )
                }
                "pi" -> return V("\\pi", null, PI)
                "e" -> return V("e", null, E)
            }
            require(name.isNotEmpty() && take('(')) { "请补全算式" }
            val a = sum()
            val b = if (take(',')) sum() else null
            require(take(')')) { "请补齐右括号" }
            if (b == null) return function(name, a)
            val x = a.integer()
            val y = b.integer()
            val t = "(" + a.tex + "," + b.tex + ")"
            return when (name) {
                "c",
                "ncr" -> V("C$t", permutation(x, y, true))
                "a",
                "npr" -> V("A$t", permutation(x, y, false))
                "gcd" -> V("\\mathrm{gcd}$t", Rational(x.gcd(y)))
                "lcm" ->
                    V(
                        "\\mathrm{lcm}$t",
                        Rational(if (x.signum() == 0) BigInteger.ZERO else (x / x.gcd(y) * y).abs()),
                    )
                else -> error("不支持的双参数函数")
            }
        }

        private fun function(name: String, a: V): V {
            val t = "(" + a.tex + ")"
            if (name == "factor") {
                val f = factors(a.integer())
                val sup = "⁰¹²³⁴⁵⁶⁷⁸⁹"
                val text =
                    f.entries.joinToString(" × ") { (k, v) ->
                        "$k" + if (v == 1) "" else "$v".map { sup[it - '0'] }.joinToString("")
                    }
                val latex =
                    f.entries.joinToString(" \\times ") { (k, v) ->
                        if (v == 1) "$k" else "$k^{$v}"
                    }
                return V(a.tex, a.q, a.d, text.ifEmpty { "1" }, latex.ifEmpty { "1" })
            }
            if (name == "sqrt") {
                require(a.d >= 0) { "实数开方不能为负" }
                val tex = "\\sqrt{" + a.tex + "}"
                if (a.q == null) return V(tex, null, sqrt(a.d))
                val (c, r) = radical(a.q)
                return if (r == BigInteger.ONE) V(tex, c)
                else V(tex, null, sqrt(a.d), rootText(c, r, false), rootText(c, r, true))
            }
            val deg = unit == AngleUnit.DEG
            val x = if (deg) Math.toRadians(a.d) else a.d
            fun angle(d: Double) = if (deg) Math.toDegrees(d) else d
            val d =
                when (name) {
                    "sin" -> sin(x)
                    "cos" -> cos(x)
                    "tan" -> {
                        require(abs(cos(x)) > 1e-14) { "此角度的正切无定义" }
                        tan(x)
                    }
                    "asin" -> angle(asin(a.d))
                    "acos" -> angle(acos(a.d))
                    "atan" -> angle(atan(a.d))
                    "ln" -> ln(a.d)
                    else -> error("请检查函数名或参数个数")
                }
            val arg =
                if (deg && name in listOf("sin", "cos", "tan")) "(" + a.tex + "^{\\mathrm{°}})"
                else t
            val inverse = name in listOf("asin", "acos", "atan")
            val fn = if (inverse) "arc" + name.drop(1) else name
            val scale = if (deg && inverse) "\\times\\frac{180}{\\pi}" else ""
            val exactZero =
                deg &&
                    when (name) {
                        "sin",
                        "tan" -> a.d % 180 == 0.0
                        "cos" -> abs(a.d) % 180 == 90.0
                        else -> false
                    }
            return V("\\$fn$arg$scale", null, if (exactZero) 0.0 else d)
        }
    }

    fun quadratic(values: List<String>): CalcReport {
        val (a, b, c) = values.map(Rational::parse)
        require(a != zero) { "二次项系数不能为零" }
        val delta = b * b - Rational(4) * a * c
        val h = -b / (Rational(2) * a)
        val k = -delta / (Rational(4) * a)
        val (coef, n) = radical((if (delta < zero) -delta else delta) / (Rational(4) * a * a))
        fun solution(tex: Boolean): String {
            fun r(q: Rational) = if (tex) q.tex() else q.toString()
            if (delta == zero) return r(h)
            if (delta > zero && n == BigInteger.ONE) return r(h + coef) + ", " + r(h - coef)
            return (if (h == zero) "" else r(h)) +
                (if (tex) "\\pm " else " ± ") +
                rootText(coef, n, tex, delta < zero)
        }
        val rows =
            listOf(
                "判别式 Δ" to "$delta",
                "解 x" to solution(false),
                "对称轴" to "x = $h",
                "顶点" to "($h, $k)",
            )
        return CalcReport(
            rows,
            "\\Delta=" +
                delta.tex() +
                ",\\quad x=" +
                solution(true) +
                ",\\quad V=(" +
                h.tex() +
                "," +
                k.tex() +
                ")",
        )
    }

    fun linear(values: List<String>, n: Int): CalcReport {
        require(n in 2..3 && values.size == n * (n + 1))
        val m =
            values.map(Rational::parse).chunked(n + 1).map { it.toMutableList() }.toMutableList()
        var rank = 0
        for (j in 0 until n) {
            val pivot = (rank until n).firstOrNull { m[it][j] != zero } ?: continue
            java.util.Collections.swap(m, pivot, rank)
            val scale = m[rank][j]
            for (k in j..n) m[rank][k] = m[rank][k] / scale
            for (i in 0 until n) if (i != rank) {
                val f = m[i][j]
                for (k in j..n) m[i][k] = m[i][k] - m[rank][k] * f
            }
            rank++
        }
        if (rank < n) {
            val msg = if (m.drop(rank).any { it[n] != zero }) "无解" else "无穷多解"
            return CalcReport(listOf("方程组" to msg), "\\text{$msg}")
        }
        val vars = "xyz".take(n).map { it.toString() }
        return CalcReport(
            listOf("方程组" to "唯一解") + vars.mapIndexed { i, v -> v to m[i][n].toString() },
            vars.mapIndexed { i, v -> v + "=" + m[i][n].tex() }.joinToString(",\\quad "),
        )
    }

    fun statistics(raw: String): CalcReport {
        require(raw.isNotBlank() && raw.length <= 16000) { "请输入数据，最多 16000 个字符" }
        val data =
            raw.trim()
                .split(Regex("[,，\\s]+"))
                .filter(String::isNotEmpty)
                .map(Rational::parse)
                .sorted()
        require(data.isNotEmpty()) { "请输入至少一个数" }
        val count = data.size
        val total = data.fold(zero, Rational::plus)
        val mean = total / Rational(count)
        val median = (data[count / 2] + data[(count - 1) / 2]) / Rational(2)
        val groups = data.groupingBy { it }.eachCount()
        val maxCount = groups.values.maxOrNull()
        val modes =
            groups
                .filterValues { it == maxCount }
                .keys
                .takeIf { groups.size == 1 || it.size < groups.size }
        val range = data.last() - data.first()
        val ss = data.fold(zero) { sum, v -> sum + (v - mean) * (v - mean) }
        val rows =
            mutableListOf(
                "样本量" to "$count",
                "总和" to "$total",
                "平均数" to ("$mean" + approx(mean)),
                "中位数" to "$median",
                "众数" to (modes?.joinToString() ?: "无"),
                "极差" to "$range",
            )
        val tex =
            mutableListOf(
                "n=$count",
                "\\sum x=" + total.tex(),
                "\\mathrm{x̄}=" + mean.tex(),
                "M_e=" + median.tex(),
                "M_o=" + (modes?.joinToString { it.tex() } ?: "\\text{无}"),
                "R=" + range.tex(),
            )
        for (sample in listOf(false, true)) {
            val label = if (sample) "样本" else "总体"
            val symbol = if (sample) "s" else "\\sigma"
            if (sample && count == 1) {
                rows += "样本方差与标准差" to "至少需要两个数"
                break
            }
            val v = ss / Rational(if (sample) count - 1 else count)
            rows += label + "方差" to ("$v" + approx(v))
            rows += label + "标准差" to fmt(sqrt(v.decimal()))
            tex += symbol + "^2=" + v.tex()
            val (c, rad) = radical(v)
            tex += symbol + "=" + rootText(c, rad, true)
        }
        return CalcReport(rows, tex.joinToString(",\\quad "))
    }

    fun table(expression: String, start: String, end: String, step: String): CalcReport {
        require(
            expression.length in 1..160 && expression.matches(Regex("[a-zA-Z0-9π√+*/^() .×÷−-]+"))
        ) {
            "请检查 f(x) 算式"
        }
        val first = Rational.parse(start)
        val last = Rational.parse(end)
        val dx = Rational.parse(step)
        require(dx != zero) { "步长不能为零" }
        val span = (last - first) / dx
        require(span >= zero) { "步长方向与区间不符" }
        require(span < Rational(200)) { "数表最多 200 行，请增大步长" }
        val expr = MathExpressionEngine.parse(expression.replace('−', '-').replace("√", "sqrt"))
        val rows =
            (0..(span.numerator / span.denominator).toInt()).map {
                val x = first + dx * Rational(it)
                val y = MathExpressionEngine.evaluate(expr, x.decimal())
                x.toString() to if (y.isFinite()) fmt(y) else "未定义"
            }
        return CalcReport(
            rows,
            "\\begin{array}{cc}x&f(x)" +
                rows.take(10).joinToString("") { (x, y) ->
                    "\\\\" + Rational.parse(x).tex() + "&" + if (y == "未定义") "\\text{未定义}" else y
                } +
                "\\end{array}",
        )
    }
}
