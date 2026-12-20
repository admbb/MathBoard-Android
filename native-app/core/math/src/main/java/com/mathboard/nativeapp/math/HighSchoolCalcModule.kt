package com.mathboard.nativeapp.math

import com.mathboard.nativeapp.rust.RustMathCore
import kotlin.math.*

object HighSchoolCalcModule {
    val presets =
        linkedMapOf(
            "复数+" to "1,2;3,4",
            "复数−" to "1,2;3,4",
            "复数×" to "1,2;3,4",
            "复数÷" to "1,2;3,4",
            "共轭" to "1,2",
            "极坐标" to "1,2",
            "转直角" to "2,π/3",
            "向量模" to "1,2,3",
            "点积" to "1,2;3,4",
            "叉积" to "1,2,3;4,5,6",
            "夹角余弦" to "1,2;3,4",
            "∑" to "x^2,1,10",
            "∏" to "x,1,6",
            "二项概率" to "10,1/2,3",
            "Φ" to "1.96",
            "d/dx" to "x^3*e^x",
            "∫" to "sin(x),0,π",
            "lim" to "sin(x)/x,0",
            "泰勒" to "sin,5",
            "回归" to "1,2;2,4;3,5",
        )

    fun run(op: String, input: String): Lesson {
        require(input.length <= 512)
        val raw = input.replace('，', ',').replace('；', ';')
        val lhs = "$op($raw)"
        val v = raw.split(',').map { it.trim() }
        fun eval(s: String) = ScientificCalcEngine.evaluate(s, AngleUnit.RAD)
        fun num(i: Int) = eval(v[i]).value
        fun real(x: Double): Lesson {
            require(x.isFinite()) { "结果未定义" }
            return Lesson(lhs, approx(x), relation = "≈")
        }
        fun exact(q: Rational) = Lesson(lhs, q.tex(), approx(q.decimal()), reference = q.toString())
        when (op) {
            "d/dx" ->
                return Lesson(
                    "\\frac{d}{dx}(" + CalcLatexFormatter.tex(raw) + ")",
                    CalcLatexFormatter.tex(RustMathCore.derivative(raw).getOrThrow()),
                )
            "∫" ->
                return real(RustMathCore.definiteIntegral(v[0], num(1), num(2)).getOrThrow())
                    .copy(lhs = "∫_{${v[1]}}^{${v[2]}} " + CalcLatexFormatter.tex(v[0]) + " dx")
            "lim" -> {
                val f = MathExpressionEngine.parse(v[0])
                val a = num(1)
                fun side(h: Double) = MathExpressionEngine.evaluate(f, a + h)
                val samples = listOf(1e-5, 1e-6, 1e-7).flatMap { listOf(side(-it), side(it)) }
                val x = samples.takeLast(2).average()
                require(samples.all { abs(it - x) < .0001 * max(1.0, abs(x)) }) { "双侧未收敛" }
                return real(x)
                    .copy(
                        steps =
                            samples.chunked(2).map {
                                "左 " + approx(it.first()) + "  右 " + approx(it.last())
                            }
                    )
            }
            "泰勒" -> {
                val n = v[1].toInt()
                require(n in 1..15 && v[0] in listOf("sin", "cos", "exp", "ln(1+x)")) {
                    "支持 sin、cos、exp、ln(1+x)，1–15 项"
                }
                val terms =
                    (0 until n).map { i ->
                        val k =
                            when (v[0]) {
                                "sin" -> 2 * i + 1
                                "cos" -> 2 * i
                                "exp" -> i
                                else -> i + 1
                            }
                        val den =
                            if (v[0] == "ln(1+x)") Rational(k)
                            else (1..k).fold(one) { a, j -> a * Rational(j) }
                        (if (i == 0) "" else if (i % 2 == 1 && v[0] != "exp") "−" else "+") +
                            (if (den == one && k > 0) "" else (one / den).tex()) +
                            when (k) {
                                0 -> ""
                                1 -> "x"
                                else -> "x^{$k}"
                            }
                    }
                return Lesson(lhs, terms.joinToString("") + "+…")
            }
            "∑",
            "∏" -> {
                val lo = v[1].toInt()
                val hi = v[2].toInt()
                require(hi.toLong() - lo in 0L..500L) { "范围限 501 项" }
                val result =
                    (lo..hi).fold(if (op == "∑") zero else one) { acc, i ->
                        val q =
                            requireNotNull(
                                eval(
                                        CalcEvalAndVerifyModule.substitute(
                                            v[0],
                                            mapOf("x" to "$i", "n" to "$i"),
                                        )
                                    )
                                    .rational
                            ) {
                                "请输入有理项"
                            }
                        (if (op == "∑") acc + q else acc * q).also {
                            require(it.numerator.bitLength() + it.denominator.bitLength() < 8192)
                        }
                    }
                return exact(result)
            }
            "二项概率" -> {
                val n = v[0].toInt()
                val k = v[2].toInt()
                require(k in 0..n && n <= 200 && num(1) in 0.0..1.0)
                if (num(1) == 0.0 || num(1) == 1.0)
                    return exact(if (k == num(1).toInt() * n) one else zero)
                return TeachingCalcEngine.calculate("C($n,$k)*(${v[1]})^$k*(1-(${v[1]}))^${n-k}")
                    .copy(lhs = lhs)
            }
            "Φ" -> {
                val z = num(0).coerceIn(-9.0, 9.0)
                return real(
                    .5 +
                        z / 2000 *
                            (0 until 2000).sumOf { exp(-.5 * ((it + .5) * z / 2000).pow(2)) } /
                            sqrt(2 * PI)
                )
            }
            "转直角" ->
                return Lesson(
                    lhs,
                    approx(num(0) * cos(num(1))) + "+(" + approx(num(0) * sin(num(1))) + ")i",
                    relation = "≈",
                )
        }
        val rows = raw.split(';').map { row -> row.split(',').map { Rational.parse(it) } }
        val a = rows.first()
        val b = rows.last()
        if (op == "回归") {
            require(rows.size >= 2 && rows.all { it.size == 2 })
            val n = Rational(rows.size)
            fun sum(f: (List<Rational>) -> Rational) = rows.fold(zero) { s, t -> s + f(t) }
            val x = sum { it[0] } / n
            val y = sum { it[1] } / n
            val xx = sum { (it[0] - x) * (it[0] - x) }
            val yy = sum { (it[1] - y) * (it[1] - y) }
            val xy = sum { (it[0] - x) * (it[1] - y) }
            val m = xy / xx
            val c = y - m * x
            val r = if (yy == zero) "未定义" else approx(xy.decimal() / sqrt((xx * yy).decimal()))
            return Lesson(
                "回归直线",
                "y=" + m.tex() + "x+(" + c.tex() + ")",
                "r=$r",
                listOf(
                    "平均 x=" + x.tex() + ", 平均 y=" + y.tex(),
                    "s_x^2=" + (xx / (n - one)).tex(),
                    "r=$r",
                ),
                relation = " ",
            )
        }
        require(a.size == b.size && a.size in 2..3)
        fun dot(u: List<Rational>, v: List<Rational>) =
            u.indices.fold(zero) { s, i -> s + u[i] * v[i] }
        fun root(q: Rational) = eval("sqrt($q)").answerTex
        if (op == "向量模") return Lesson(lhs, root(dot(a, a)))
        if (op !in listOf("共轭", "极坐标")) require(rows.size == 2)
        when (op) {
            "点积" -> return exact(dot(a, b))
            "夹角余弦" -> {
                val d = dot(a, a) * dot(b, b)
                require(d != zero)
                return Lesson(lhs, "\\frac{" + dot(a, b).tex() + "}{" + root(d) + "}")
            }
            "叉积" -> {
                if (a.size == 2) return exact(a[0] * b[1] - a[1] * b[0])
                return Lesson(
                    lhs,
                    a.indices.joinToString(",", "(", ")") {
                        val i = (it + 1) % 3
                        val j = (it + 2) % 3
                        (a[i] * b[j] - a[j] * b[i]).tex()
                    },
                )
            }
        }
        require(a.size == 2)
        val (x, y) = a
        val (u, w) = b
        val (p, q) =
            when (op) {
                "复数+" -> x + u to y + w
                "复数−" -> x - u to y - w
                "复数×" -> x * u - y * w to x * w + y * u
                "复数÷" -> (x * u + y * w) / dot(b, b) to (y * u - x * w) / dot(b, b)
                "共轭" -> x to -y
                else -> x to y
            }
        val cart = p.tex() + (if (q < zero) "" else "+") + q.tex() + "i"
        val norm = root(p * p + q * q)
        val polar =
            if (p == zero && q == zero) "0"
            else norm + "∠" + approx(atan2(q.decimal(), p.decimal()))
        val forms = if (op == "极坐标") listOf(polar, cart) else listOf(cart, polar)
        return Lesson(lhs, forms.first(), "模=" + norm, forms = forms)
    }
}
