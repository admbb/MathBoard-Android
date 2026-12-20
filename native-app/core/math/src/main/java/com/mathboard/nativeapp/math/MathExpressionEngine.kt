package com.mathboard.nativeapp.math

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/**
 * 100% Offline Pure Kotlin Math Expression Parser, Function Evaluator,
 * Symbolic Derivative Engine, Definite Integral (Simpson), and Equation Solver.
 */
object MathExpressionEngine {

    sealed class Expr {
        data class Num(val v: Double) : Expr()
        data class Var(val name: String) : Expr()
        data class Neg(val e: Expr) : Expr()
        data class Bin(val op: Char, val l: Expr, val r: Expr) : Expr()
        data class Call(val fn: String, val arg: Expr) : Expr()
    }

    fun parse(rawInput: String): Expr {
        val cleaned = normalizeInput(rawInput)
        val tokens = tokenize(cleaned)
        val parser = Parser(tokens)
        val expr = parser.parseExpression()
        if (!parser.isAtEnd()) throw IllegalArgumentException("公式语法有误：多余符号 ${parser.peek()}")
        return expr
    }

    fun evaluate(expr: Expr, x: Double = 0.0): Double = when (expr) {
        is Expr.Num -> expr.v
        is Expr.Var -> when (expr.name.lowercase()) {
            "x" -> x
            "pi" -> PI
            "e" -> kotlin.math.E
            else -> throw IllegalArgumentException("未知变量: ${expr.name}")
        }
        is Expr.Neg -> -evaluate(expr.e, x)
        is Expr.Bin -> {
            val a = evaluate(expr.l, x)
            val b = evaluate(expr.r, x)
            when (expr.op) {
                '+' -> a + b
                '-' -> a - b
                '*' -> a * b
                '/' -> a / b
                '^' -> a.pow(b)
                else -> Double.NaN
            }
        }
        is Expr.Call -> {
            val v = evaluate(expr.arg, x)
            when (expr.fn.lowercase()) {
                "sin" -> sin(v)
                "cos" -> cos(v)
                "tan" -> tan(v)
                "asin" -> asin(v)
                "acos" -> acos(v)
                "atan" -> atan(v)
                "sqrt" -> sqrt(v)
                "abs" -> abs(v)
                "ln" -> ln(v)
                "log" -> log10(v)
                "exp" -> exp(v)
                else -> throw IllegalArgumentException("不支持的函数: ${expr.fn}")
            }
        }
    }

    /** Symbolic derivative d/dx with algebraic simplification */
    fun derivative(e: Expr, v: String = "x"): Expr = simplify(diffRaw(e, v))

    private fun diffRaw(e: Expr, v: String): Expr = when (e) {
        is Expr.Num -> Expr.Num(0.0)
        is Expr.Var -> Expr.Num(if (e.name.equals(v, ignoreCase = true)) 1.0 else 0.0)
        is Expr.Neg -> Expr.Neg(diffRaw(e.e, v))
        is Expr.Bin -> when (e.op) {
            '+' -> Expr.Bin('+', diffRaw(e.l, v), diffRaw(e.r, v))
            '-' -> Expr.Bin('-', diffRaw(e.l, v), diffRaw(e.r, v))
            '*' -> Expr.Bin('+', Expr.Bin('*', diffRaw(e.l, v), e.r), Expr.Bin('*', e.l, diffRaw(e.r, v)))
            '/' -> Expr.Bin(
                '/',
                Expr.Bin('-', Expr.Bin('*', diffRaw(e.l, v), e.r), Expr.Bin('*', e.l, diffRaw(e.r, v))),
                Expr.Bin('^', e.r, Expr.Num(2.0))
            )
            '^' -> {
                if (e.r is Expr.Num) {
                    // Power rule: n * u^(n-1) * u'
                    Expr.Bin(
                        '*',
                        Expr.Bin('*', Expr.Num(e.r.v), Expr.Bin('^', e.l, Expr.Num(e.r.v - 1.0))),
                        diffRaw(e.l, v)
                    )
                } else {
                    // General: u^w * (w'*ln(u) + w*u'/u)
                    Expr.Bin(
                        '*',
                        e,
                        Expr.Bin(
                            '+',
                            Expr.Bin('*', diffRaw(e.r, v), Expr.Call("ln", e.l)),
                            Expr.Bin('/', Expr.Bin('*', e.r, diffRaw(e.l, v)), e.l)
                        )
                    )
                }
            }
            else -> Expr.Num(0.0)
        }
        is Expr.Call -> {
            val du = diffRaw(e.arg, v)
            val outer = when (e.fn.lowercase()) {
                "sin" -> Expr.Call("cos", e.arg)
                "cos" -> Expr.Neg(Expr.Call("sin", e.arg))
                "tan" -> Expr.Bin('/', Expr.Num(1.0), Expr.Bin('^', Expr.Call("cos", e.arg), Expr.Num(2.0)))
                "exp" -> Expr.Call("exp", e.arg)
                "ln" -> Expr.Bin('/', Expr.Num(1.0), e.arg)
                "sqrt" -> Expr.Bin('/', Expr.Num(1.0), Expr.Bin('*', Expr.Num(2.0), Expr.Call("sqrt", e.arg)))
                else -> Expr.Num(0.0)
            }
            Expr.Bin('*', outer, du)
        }
    }

    fun simplify(e: Expr): Expr = when (e) {
        is Expr.Num, is Expr.Var -> e
        is Expr.Neg -> {
            val inner = simplify(e.e)
            when (inner) {
                is Expr.Num -> Expr.Num(-inner.v)
                is Expr.Neg -> inner.e
                else -> Expr.Neg(inner)
            }
        }
        is Expr.Call -> Expr.Call(e.fn, simplify(e.arg))
        is Expr.Bin -> {
            val l = simplify(e.l)
            val r = simplify(e.r)
            val folded = if (l is Expr.Num && r is Expr.Num) {
                val res = evaluate(Expr.Bin(e.op, l, r))
                if (res.isFinite()) Expr.Num(res) else null
            } else null
            folded ?: when (e.op) {
                '+' -> when {
                    l is Expr.Num && l.v == 0.0 -> r
                    r is Expr.Num && r.v == 0.0 -> l
                    else -> Expr.Bin('+', l, r)
                }
                '-' -> when {
                    r is Expr.Num && r.v == 0.0 -> l
                    l is Expr.Num && l.v == 0.0 -> simplify(Expr.Neg(r))
                    else -> Expr.Bin('-', l, r)
                }
                '*' -> when {
                    (l is Expr.Num && l.v == 0.0) || (r is Expr.Num && r.v == 0.0) -> Expr.Num(0.0)
                    l is Expr.Num && l.v == 1.0 -> r
                    r is Expr.Num && r.v == 1.0 -> l
                    else -> Expr.Bin('*', l, r)
                }
                '/' -> when {
                    l is Expr.Num && l.v == 0.0 -> Expr.Num(0.0)
                    r is Expr.Num && r.v == 1.0 -> l
                    else -> Expr.Bin('/', l, r)
                }
                '^' -> when {
                    r is Expr.Num && r.v == 0.0 -> Expr.Num(1.0)
                    r is Expr.Num && r.v == 1.0 -> l
                    else -> Expr.Bin('^', l, r)
                }
                else -> Expr.Bin(e.op, l, r)
            }
        }
    }

    fun formatExpr(e: Expr): String = when (e) {
        is Expr.Num -> formatNumber(e.v)
        is Expr.Var -> e.name
        is Expr.Neg -> "-${wrapIfBin(e.e)}"
        is Expr.Call -> "${e.fn}(${formatExpr(e.arg)})"
        is Expr.Bin -> {
            val ls = formatExpr(e.l)
            val rs = formatExpr(e.r)
            when (e.op) {
                '+' -> "$ls + $rs"
                '-' -> "$ls - ${wrapIfAddSub(e.r)}"
                '*' -> "${wrapIfAddSub(e.l)}*${wrapIfAddSub(e.r)}"
                '/' -> "${wrapIfAddSub(e.l)}/${wrapIfBin(e.r)}"
                '^' -> "${wrapIfBin(e.l)}^${wrapIfBin(e.r)}"
                else -> "$ls${e.op}$rs"
            }
        }
    }

    private fun wrapIfAddSub(e: Expr): String =
        if (e is Expr.Bin && (e.op == '+' || e.op == '-')) "(${formatExpr(e)})" else formatExpr(e)

    private fun wrapIfBin(e: Expr): String =
        if (e is Expr.Bin) "(${formatExpr(e)})" else formatExpr(e)

    /** High-precision composite Simpson definite integral on [a, b] */
    fun definiteIntegral(expr: Expr, a: Double, b: Double, n: Int = 400): Double {
        val steps = if (n % 2 == 0) n else n + 1
        val h = (b - a) / steps
        var sum = evaluate(expr, a) + evaluate(expr, b)
        for (i in 1 until steps) {
            val x = a + i * h
            val y = evaluate(expr, x)
            if (y.isFinite()) {
                sum += (if (i % 2 == 0) 2.0 else 4.0) * y
            }
        }
        return sum * h / 3.0
    }

    /** Solves f(x) = 0 numerically across [-50, 50] using sign-change scan + bisection/Newton refinement */
    fun solveRoots(rawEquation: String): List<Double> {
        val parts = rawEquation.split("=")
        val expr = if (parts.size == 2) {
            Expr.Bin('-', parse(parts[0]), parse(parts[1]))
        } else {
            parse(rawEquation)
        }
        val roots = mutableListOf<Double>()
        val step = 0.25
        var x = -50.0
        while (x < 50.0) {
            val y1 = evaluate(expr, x)
            val y2 = evaluate(expr, x + step)
            if (y1.isFinite() && abs(y1) < 1e-7) {
                addUniqueRoot(roots, x)
            } else if (y1.isFinite() && y2.isFinite() && y1 * y2 < 0.0) {
                var lo = x
                var hi = x + step
                var yLo = y1
                repeat(48) {
                    val mid = (lo + hi) * 0.5
                    val yMid = evaluate(expr, mid)
                    if (yLo * yMid <= 0.0) {
                        hi = mid
                    } else {
                        lo = mid
                        yLo = yMid
                    }
                }
                addUniqueRoot(roots, (lo + hi) * 0.5)
            }
            x += step
        }
        return roots
    }

    private fun addUniqueRoot(roots: MutableList<Double>, cand: Double) {
        val rounded = if (abs(cand) < 1e-6) 0.0 else cand
        if (roots.none { abs(it - rounded) < 1e-3 }) {
            roots.add(rounded)
        }
    }

    fun formatNumber(v: Double): String {
        if (!v.isFinite()) return "未定义"
        val rounded = kotlin.math.round(v)
        return if (abs(v - rounded) < 1e-7) rounded.toLong().toString()
        else "%.4f".format(v).trimEnd('0').trimEnd('.')
    }

    private fun normalizeInput(raw: String): String {
        var s = raw.trim()
            .replace(" ", "")
            .replace("×", "*")
            .replace("·", "*")
            .replace("÷", "/")
            .replace("−", "-")
            .replace("（", "(")
            .replace("）", ")")
            .replace("π", "pi")
            .replace("\\pi", "pi")
            .replace("\\sin", "sin")
            .replace("\\cos", "cos")
            .replace("\\tan", "tan")
            .replace("\\ln", "ln")
            .replace("\\sqrt", "sqrt")
        if (s.startsWith("y=") || s.startsWith("f(x)=")) {
            s = s.substringAfter("=")
        }
        return s
    }

    private fun tokenize(s: String): List<String> {
        val raw = mutableListOf<String>()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c.isDigit() || c == '.' -> {
                    val start = i
                    while (i < s.length && (s[i].isDigit() || s[i] == '.')) i++
                    raw.add(s.substring(start, i))
                }
                c.isLetter() -> {
                    val start = i
                    while (i < s.length && s[i].isLetter()) i++
                    raw.add(s.substring(start, i))
                }
                c in "+-*/^()" -> {
                    raw.add(c.toString())
                    i++
                }
                c.isWhitespace() -> i++
                else -> throw IllegalArgumentException("公式包含不支持的符号：$c")
            }
        }
        // Insert implicit multiplication: 2x -> 2*x, 2(x+1) -> 2*(x+1), xsin(x) -> x*sin(x), )( -> )*(
        val out = mutableListOf<String>()
        val funcs = setOf("sin", "cos", "tan", "asin", "acos", "atan", "sqrt", "abs", "ln", "log", "exp")
        for (idx in raw.indices) {
            val cur = raw[idx]
            if (idx > 0) {
                val prev = raw[idx - 1]
                val prevIsVal = prev[0].isDigit() || prev == ")" || (prev[0].isLetter() && prev.lowercase() !in funcs)
                val curStartsVal = cur == "(" || cur[0].isLetter()
                if (prevIsVal && curStartsVal && !(prev.lowercase() in funcs && cur == "(")) {
                    out.add("*")
                }
            }
            out.add(cur)
        }
        return out
    }

    private class Parser(private val tokens: List<String>) {
        private var pos = 0

        fun isAtEnd(): Boolean = pos >= tokens.size
        fun peek(): String = tokens.getOrElse(pos) { "" }
        private fun next(): String = tokens[pos++]

        fun parseExpression(): Expr {
            var left = parseTerm()
            while (!isAtEnd() && (peek() == "+" || peek() == "-")) {
                val op = next()[0]
                left = Expr.Bin(op, left, parseTerm())
            }
            return left
        }

        private fun parseTerm(): Expr {
            var left = parsePower()
            while (!isAtEnd() && (peek() == "*" || peek() == "/")) {
                val op = next()[0]
                left = Expr.Bin(op, left, parsePower())
            }
            return left
        }

        private fun parsePower(): Expr {
            val base = parseUnary()
            if (!isAtEnd() && peek() == "^") {
                next()
                return Expr.Bin('^', base, parsePower())
            }
            return base
        }

        private fun parseUnary(): Expr {
            if (!isAtEnd() && peek() == "-") {
                next()
                return Expr.Neg(parseUnary())
            }
            if (!isAtEnd() && peek() == "+") {
                next()
                return parseUnary()
            }
            return parsePrimary()
        }

        private fun parsePrimary(): Expr {
            if (isAtEnd()) throw IllegalArgumentException("公式不完整")
            val tok = next()
            if (tok == "(") {
                val e = parseExpression()
                if (isAtEnd() || next() != ")") throw IllegalArgumentException("缺少右括号 )")
                return e
            }
            tok.toDoubleOrNull()?.let { return Expr.Num(it) }
            if (tok[0].isLetter()) {
                if (!isAtEnd() && peek() == "(") {
                    next()
                    val arg = parseExpression()
                    if (isAtEnd() || next() != ")") throw IllegalArgumentException("函数缺少右括号")
                    return Expr.Call(tok, arg)
                }
                return Expr.Var(tok)
            }
            throw IllegalArgumentException("无法解析符号: $tok")
        }
    }
}
