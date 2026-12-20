package com.mathboard.nativeapp.math

import kotlin.random.Random

internal val zero = Rational(0)
internal val one = Rational(1)

internal fun cases(vararg rows: String) =
    "\\begin{cases}" + rows.joinToString("\\\\") + "\\end{cases}"

internal fun approx(x: Double) =
    "%.8g"
        .format(java.util.Locale.ROOT, x)
        .replace(Regex("""(\.\d*?)0+(?=e|$)"""), "$1")
        .replace(Regex("""\.(?=e|$)"""), "")

object EquationSolverEngine {
    // Only accept affine expressions. No numerical guessing from a few sample points.
    private data class Linear(
        val x: Rational = zero,
        val y: Rational = zero,
        val c: Rational = zero,
    ) {
        fun scale(q: Rational) = Linear(x * q, y * q, c * q)

        operator fun plus(b: Linear) = Linear(x + b.x, y + b.y, c + b.c)

        val scalar
            get() = x == zero && y == zero
    }

    private class Reader(val s: String) {
        var i = 0

        fun peek() = s.getOrNull(i) ?: ' '

        fun eat(ch: Char) =
            if (peek() == ch) {
                i++
                true
            } else false

        fun atom(): Linear {
            if (eat('-')) return atom().scale(-one)
            if (eat('+')) return atom()
            if (eat('(')) return sum().also { require(eat(')')) { "缺少右括号" } }
            if (eat('x')) return Linear(x = one)
            if (eat('y')) return Linear(y = one)
            val start = i
            while (peek().isDigit() || peek() == '.') i++
            require(i > start) { "请输入一次方程" }
            return Linear(c = Rational.parse(s.substring(start, i)))
        }

        fun term(): Linear {
            var a = atom()
            while (peek() in "*/xy(") {
                val div = eat('/')
                if (!div) eat('*')
                val b = atom()
                a =
                    when {
                        b.scalar -> a.scale(if (div) one / b.c else b.c)
                        !div && a.scalar -> b.scale(a.c)
                        else -> error("仅支持一次式与常数分母")
                    }
            }
            return a
        }

        fun sum(): Linear {
            var a = term()
            while (peek() in "+-") {
                val sign = if (s[i++] == '-') -one else one
                a += term().scale(sign)
            }
            return a
        }

        fun read() = sum().also { require(i == s.length) { "无法识别系数" } }
    }

    fun coefficients(raw: String): List<String> {
        val rows =
            raw.substringAfter("\\begin{cases}")
                .substringBefore("\\end{cases}")
                .replace("&", "")
                .split("\\\\", "\n")
                .filter { it.isNotBlank() }
        require(rows.size in 1..2) { "请输入一行或两行方程" }
        return rows
            .flatMap { row ->
                val terms = CalcLatexFormatter.clean(row).split('=')
                require(terms.size == 2 && terms.all { it.length in 1..160 }) { "请检查等号两侧" }
                val (a, b) = terms.map { Reader(it).read() }
                if (rows.size == 1) {
                    require(a.y == zero && b.y == zero) { "需要两个方程" }
                    listOf(a.x, a.c, b.x, b.c)
                } else listOf(a.x - b.x, a.y - b.y, b.c - a.c)
            }
            .map { it.toString() }
    }

    fun solve(kind: Int, values: List<String>, complex: Boolean = true): Lesson {
        if (kind == 3) {
            val raw = values.first()
            val v = coefficients(raw)
            val r = solve(if (v.size == 6) 1 else 0, v, complex)
            if (v.size == 6) return r
            val l = v.map { Rational.parse(it).denominator }.reduce { a, b -> a * b / a.gcd(b) }
            val (a, b, c, d) = v.map { Rational.parse(it) * Rational(l) }
            val simplified = solve(0, listOf(a, b, c, d).map { it.toString() }, complex)
            return simplified.copy(
                lhs = CalcLatexFormatter.tex(raw),
                steps = listOf("去分母 × $l", simplified.lhs) + simplified.steps,
            )
        }
        val v =
            values.mapIndexed { i, t ->
                Rational.parse(if (kind == 0 && i == 2 && t.isBlank()) "0" else t)
            }
        val (a, b, c) = v
        fun term(q: Rational, name: String) = (if (q < zero) "" else "+") + q.tex() + name
        if (kind == 0) {
            val d = v[3]
            val p = a - c
            val q = d - b
            val lhs = a.tex() + "x" + term(b, "") + "=" + c.tex() + "x" + term(d, "")
            val steps =
                listOf(
                    "(" + a.tex() + "−(" + c.tex() + "))x=" + d.tex() + "−(" + b.tex() + ")",
                    p.tex() + "x=" + q.tex(),
                )
            if (p == zero) return Lesson(lhs, if (q == zero) "恒成立" else "无解", steps = steps)
            val x = q / p
            return Lesson(
                lhs,
                "x=" + x.tex(),
                approx(x.decimal()),
                steps + "x=" + q.tex() + "÷(" + p.tex() + ")",
                x.toString(),
                listOf("x=" + x.tex(), "x≈" + approx(x.decimal())),
                relation = " ⇒ ",
            )
        }
        if (kind == 2) {
            val delta = b * b - Rational(4) * a * c
            val report = ScientificCalcEngine.quadratic(values)
            val lhs = a.tex() + "x^2" + term(b, "x") + term(c, "") + "=0"
            val ans =
                if (!complex && delta < zero) "无实根"
                else "x=" + report.latex.substringAfter("x=").substringBefore(",\\quad")
            return Lesson(
                lhs,
                ans,
                "Δ=" + delta.tex(),
                listOf(
                    "Δ=b^2−4ac=" + delta.tex(),
                    "x=\\frac{" +
                        (-b).tex() +
                        "±\\sqrt{" +
                        delta.tex() +
                        "}}{" +
                        (Rational(2) * a).tex() +
                        "}",
                    "x_1+x_2=" + (-b / a).tex() + ", x_1 x_2=" + (c / a).tex(),
                    report.rows.last().second.let { "顶点 $it" },
                ),
                relation = " ⇒ ",
            )
        }
        val (d, e, f) = v.drop(3)
        val lhs =
            cases(
                a.tex() + "x" + term(b, "y") + "=" + c.tex(),
                d.tex() + "x" + term(e, "y") + "=" + f.tex(),
            )
        val det = a * e - b * d
        if (det == zero) {
            val bad =
                a * f != c * d ||
                    b * f != c * e ||
                    (a == zero && b == zero && c != zero) ||
                    (d == zero && e == zero && f != zero)
            return Lesson(
                lhs,
                if (bad) "无解" else "无穷多解",
                steps =
                    listOf(
                        "ae−bd=0",
                        "af−cd=" + (a * f - c * d).tex() + ", bf−ce=" + (b * f - c * e).tex(),
                    ),
            )
        }
        val x = (c * e - b * f) / det
        val y = (a * f - c * d) / det
        val m = e.numerator * b.denominator
        val n = -b.numerator * e.denominator
        val g = m.gcd(n) * if (m.signum() < 0) (-1).toBigInteger() else 1.toBigInteger()
        val u = Rational(m / g)
        val w = Rational(n / g)
        return Lesson(
            lhs,
            cases("x=" + x.tex(), "y=" + y.tex()),
            "(${approx(x.decimal())}, ${approx(y.decimal())})",
            listOf(
                "①×($u)+②×($w) ⇒ " + (a * u + d * w).tex() + "x=" + (c * u + f * w).tex(),
                "x=" + x.tex(),
                "回代 " +
                    (if (b != zero) b else e).tex() +
                    "y=" +
                    (if (b != zero) c - a * x else f - d * x).tex(),
            ),
            forms =
                listOf(
                    cases("x=" + x.tex(), "y=" + y.tex()),
                    cases("x≈" + approx(x.decimal()), "y≈" + approx(y.decimal())),
                ),
            relation = " ⇒ ",
        )
    }

    fun random(kind: Int): List<String> {
        fun r() = Random.nextInt(-9, 10)
        val x = r()
        val y = r()
        val a = Random.nextInt(1, 8)
        val b = r()
        return when (kind) {
            0 -> listOf(a, b, a - 1, x + b)
            1 -> {
                val d = Random.nextInt(1, 7)
                val q = Random.nextInt(2, 5)
                val u = if (d.toBigInteger().gcd(q.toBigInteger()).toInt() == 1) d else 1
                listOf(a, 1, a * x + y, u, -q, u * x - q * y)
            }
            2 -> listOf(1, -x - y, x * y)
            else -> return listOf("$a(x-$b)=${a*(x-b)}")
        }.map { it.toString() }
    }
}
