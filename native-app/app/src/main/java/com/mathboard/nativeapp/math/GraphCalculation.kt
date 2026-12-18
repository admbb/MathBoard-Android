package com.mathboard.nativeapp.math

import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.rust.RustMathCore.Operation
import com.mathboard.nativeapp.rust.RustMathCore.calculate
import java.math.BigDecimal
import java.math.MathContext

internal enum class GraphAction(val label: String) {
    VALUE("求值"), EXPAND("展开"), DERIVATIVE("求导"), SECOND("二阶导"), TANGENT("切线"),
    PRIMITIVE("原函数"), INTEGRAL("定积分"), ROOTS("零点"), CROSS("交点"), EXTREMA("极值")
}

internal data class GraphResult(val text: String, val latex: String? = null, val curve: String? = null,
    val markers: List<Pair<Double, Double>> = emptyList())

internal object GraphCalculation {
    private val name = Regex("""(?i)(y|[a-z]\s*[(（]\s*x\s*[)）])""")

    fun expressions(input: String): List<String> {
        val parts = input.split(',', '，', ';', '；', '\n')
        require(parts.size <= 6) { "每张图最多 6 条曲线" }
        return parts.mapIndexed { i, part ->
            val sides = part.replace('＝', '=').split('=').map { it.trim() }
            require(sides.size <= 2 && sides.none { it.isEmpty() }) { "请补全第 ${i+1} 条表达式" }
            when {
                sides.size == 1 -> sides.first()
                name.matches(sides.first()) -> sides.last()
                else -> "(${sides.first()})-(${sides.last()})"
            }
        }
    }

    fun number(value: Double): String = BigDecimal.valueOf(value)
        .round(MathContext(10)).stripTrailingZeros().toPlainString()

    fun bounds(inputs: List<String>): List<Double> {
        require(inputs.size == 4) { "请输入四个坐标范围" }
        val bounds = inputs.map { raw ->
            requireNotNull(raw.trim().toDoubleOrNull()?.takeIf { it.isFinite() && kotlin.math.abs(it) <= 1e8 }) {
                "坐标范围请输入 ±1 亿以内的数字"
            }
        }
        require(bounds[1] - bounds[0] >= 1e-7 && bounds[3] - bounds[2] >= 1e-7) {
            "坐标上限须大于下限，跨度至少为 0.0000001"
        }
        return bounds
    }

    fun effective(expr: String, degrees: Boolean) =
        if (degrees) calculate(expr, Operation.DEGREES) else expr

    fun transform(card: GraphCard, fx: Double, fy: Double, panX: Double, panY: Double, zoom: Double): GraphCard {
        if (!zoom.isFinite() || zoom <= 0) return card
        fun range(lo: Double, hi: Double, focus: Double, pan: Double): Pair<Double, Double> {
            val span = hi - lo
            val next = span / zoom
            val start = lo + focus * (span - next) - pan * next
            return start to start + next
        }
        val (x0,x1) = range(card.xMin,card.xMax,fx,panX)
        val (y0,y1) = range(card.yMin,card.yMax,fy,panY)
        if (listOf(x0,x1,y0,y1).any { !it.isFinite() || kotlin.math.abs(it)>1e8 } ||
            x1-x0 < 1e-7 || y1-y0 < 1e-7) return card
        return card.copy(xMin=x0,xMax=x1,yMin=y0,yMax=y1)
    }

    fun evaluate(card: GraphCard, index: Int, action: GraphAction, lower: String, upper: String,
                 other: Int? = null): GraphResult {
        val expr = effective(card.expressions[index], card.degrees)
        fun tex(s: String) = calculate(s, Operation.LATEX)
        fun limit(s: String): Double {
            val raw = s.trim()
            require(Regex("""(?i)[0-9piπe+\-*/().\s]+""").matches(raw)) { "a、b 请输入常数，例如 pi/2" }
            return calculate(raw, Operation.VALUE).toDouble()
        }
        val a by lazy { limit(lower) }
        val b by lazy { limit(upper) }
        val f = ('f' + index).toString()
        fun symbolic(op: Operation, prefix: String, suffix: String = ""): GraphResult {
            val value = calculate(expr, op, if (op == Operation.TANGENT) a else 0.0)
            return GraphResult("$prefix = $value$suffix", "$prefix = ${tex(value)}$suffix", value)
        }
        return when (action) {
            GraphAction.EXPAND -> symbolic(Operation.EXPAND, "$f(x)")
            GraphAction.DERIVATIVE -> symbolic(Operation.DERIVATIVE, "$f'(x)")
            GraphAction.SECOND -> symbolic(Operation.SECOND, "$f''(x)")
            GraphAction.TANGENT -> symbolic(Operation.TANGENT, "y")
            GraphAction.PRIMITIVE -> symbolic(Operation.PRIMITIVE, "F(x)", " + C")
            GraphAction.VALUE -> {
                val value = number(calculate(expr, Operation.VALUE, a).toDouble())
                val text = "$f(${number(a)}) ≈ $value"
                GraphResult(text, text.replace("≈", "\\approx"))
            }
            GraphAction.INTEGRAL -> {
                val value = number(calculate(expr, Operation.INTEGRAL, a, b).toDouble())
                GraphResult("∫ [${number(a)}, ${number(b)}] $f(x) dx ≈ $value",
                    "\\int_{${number(a)}}^{${number(b)}} \\left(${tex(expr)}\\right)\\,dx \\approx $value")
            }
            GraphAction.ROOTS, GraphAction.CROSS, GraphAction.EXTREMA -> {
                val cross = action == GraphAction.CROSS
                val xy = action != GraphAction.ROOTS
                val target = if (cross) {
                    require(card.expressions.size > 1) { "求交点需要至少两条曲线" }
                    val j = other ?: (index + 1) % card.expressions.size
                    require(j != index && j !in card.hidden) { "请选择另一条可见曲线" }
                    "($expr)-(${effective(card.expressions[j], card.degrees)})"
                } else expr
                val csv = calculate(target, if (action == GraphAction.EXTREMA) Operation.EXTREMA else Operation.ROOTS, card.xMin, card.xMax)
                if (csv.isEmpty()) return GraphResult("在当前 x 范围内未检出${action.label}")
                val points = csv.split(',').map {
                    val x = it.toDouble()
                    x to if (xy) calculate(expr, Operation.VALUE, x).toDouble() else 0.0
                }
                val values = points.joinToString(", ") { (x, y) ->
                    if (xy) "(${number(x)}, ${number(y)})" else number(x)
                }
                val label = if (xy) "(x, y)" else "x"
                GraphResult("$label ≈ $values", "$label \\approx $values", markers = points)
            }
        }
    }
}
