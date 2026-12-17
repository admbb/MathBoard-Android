package com.mathboard.nativeapp.canvas

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.math.GraphCalculation
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.rust.RustMathCore
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.min

internal object FunctionPlot {
    private const val SAMPLE_COUNT = 1001
    private const val CACHE_LIMIT = 96
    private val cache = object : LinkedHashMap<String, DoubleArray>(CACHE_LIMIT, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DoubleArray>?) = size > CACHE_LIMIT
    }
    val colors = intArrayOf(0xFF2563EB.toInt(), 0xFFDC2626.toInt(), 0xFF059669.toInt(), 0xFFD97706.toInt(), 0xFF9333EA.toInt(), 0xFF0891B2.toInt())
    private fun paint(color: Int, width: Float = 0f) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        if (width > 0) {
            strokeWidth = width
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
    }

    private fun ticks(low: Double, high: Double, count: Int): List<Double> {
        val raw = (high - low) / count
        val power = 10.0.pow(floor(log10(raw)))
        val step = power * listOf(1, 2, 5, 10).firstOrNull { it * power >= raw }.let { it ?: 10 }
        val start = ceil(low / step)
        return (0..count).map { (start + it) * step }.filter { it in low..high }
    }

    private fun number(v: Double) =
        java.math.BigDecimal.valueOf(v).round(java.math.MathContext(6)).stripTrailingZeros().toPlainString()

    private val formulas = android.util.LruCache<String, String>(96)

    fun formula(expr: String, index: Int): String {
        val tex = formulas.get(expr) ?: runCatching {
            RustMathCore.calculate(expr, RustMathCore.Operation.LATEX)
        }.getOrNull()?.also { formulas.put(expr, it) } ?: expr
        return "${'f' + index}(x) = $tex"
    }

    fun drawMath(canvas: Canvas, tex: String, rect: RectF, size: Float, color: Int) {
        val ink = paint(color)
        val (w,h) = NativeMathRenderer.measureFormula(tex, size, ink)
        val scale = min(1f, min(rect.width()/w, rect.height()/h))
        if (scale <= 0f) return
        canvas.save()
        canvas.translate(rect.left, rect.centerY() - (h - .28f * size) * scale / 2)
        canvas.scale(scale, scale)
        NativeMathRenderer.drawFormula(canvas, tex, 0f, 0f, size, ink)
        canvas.restore()
    }

    private fun unit(g: GraphCard) = min(14f, min(g.width / 28, g.height / 16))
    private fun visible(g: GraphCard) = g.expressions.indices.filterNot { it in g.hidden }
    fun plotRect(g: GraphCard): RectF {
        val u = unit(g)
        return RectF(3.6f*u, 1.2f*u, g.width-1.5f*u,
            g.height - (if (visible(g).size > 3) 8.6f else 5.2f)*u)
    }

    fun sample(expr: String, g: GraphCard): DoubleArray? {
        val key = "${g.degrees}|$expr|${g.xMin}|${g.xMax}"
        synchronized(cache) { cache[key]?.let { return it } }
        val input = runCatching { GraphCalculation.effective(expr, g.degrees) }.getOrNull() ?: return null
        val result = RustMathCore.sampleCurve(input, g.xMin, g.xMax, SAMPLE_COUNT) ?: return null
        synchronized(cache) { cache[key] = result }
        return result
    }

    fun draw(canvas: Canvas, g: GraphCard, dark: Boolean) {
        val dx = g.xMax - g.xMin
        val dy = g.yMax - g.yMin
        if (dx <= 0 || dy <= 0 || !dx.isFinite() || !dy.isFinite() || g.width < 48 || g.height < 48) return
        canvas.save()
        canvas.translate(g.x, g.y)
        canvas.clipRect(0f, 0f, g.width, g.height)
        val rect = RectF(0f, 0f, g.width, g.height)
        canvas.drawRoundRect(rect, 14f, 14f, paint(if (dark) 0xFF202735.toInt() else Color.WHITE))
        val grid = paint(if (dark) 0xFF384458.toInt() else 0xFFE1E7EF.toInt(), 1f)
        canvas.drawRoundRect(rect, 14f, 14f, grid)
        val label = paint(if (dark) 0xFFD8E1F0.toInt() else 0xFF475569.toInt()).apply {
            textSize = unit(g)
        }
        val unit = label.textSize
        val plot = plotRect(g)
        fun px(x: Double) = plot.left + ((x - g.xMin) / dx).toFloat() * plot.width()
        fun py(y: Double) = plot.bottom - ((y - g.yMin) / dy).toFloat() * plot.height()
        label.textAlign = Paint.Align.CENTER
        ticks(g.xMin, g.xMax, (plot.width() / (unit * 4)).toInt().coerceIn(3, 10)).forEach { x ->
            canvas.drawLine(px(x), plot.top, px(x), plot.bottom, grid)
            canvas.drawText(number(x), px(x), plot.bottom + 1.35f * unit, label)
        }
        label.textAlign = Paint.Align.RIGHT
        ticks(g.yMin, g.yMax, 6).forEach { y ->
            canvas.drawLine(plot.left, py(y), plot.right, py(y), grid)
            canvas.drawText(number(y), plot.left - .5f * unit, py(y) + .35f * unit, label)
        }
        val axis = paint(if (dark) 0xFF91A4C0.toInt() else 0xFF64748B.toInt(), 1.6f)
        if (0.0 in g.yMin..g.yMax) {
            canvas.drawLine(plot.left, py(0.0), plot.right, py(0.0), axis)
            canvas.drawText("x", g.width - .35f * unit, py(0.0) + .3f * unit, label)
        }
        if (0.0 in g.xMin..g.xMax) {
            canvas.drawLine(px(0.0), plot.top, px(0.0), plot.bottom, axis)
            canvas.drawText("y", px(0.0) - .4f * unit, plot.top + unit, label)
        }
        label.textAlign = Paint.Align.LEFT
        val indices = visible(g)
        val columns = indices.size.coerceIn(1,3)
        val slot = (g.width - 2 * unit) / columns
        var visible = false
        indices.forEachIndexed { position, index ->
            val expr = g.expressions[index]
            val color = g.colors.getOrNull(index) ?: colors[index % colors.size]
            val line = paint(color, 2.6f)
            val start = unit + position % columns * slot
            val center = plot.bottom + (3.45f + position / columns * 3.4f) * unit
            canvas.drawLine(start, center, start + unit, center, line)
            drawMath(canvas, formula(expr,index),
                RectF(start + 1.45f*unit, center - 1.65f*unit, start + slot - .4f*unit, center + 1.65f*unit),
                unit * 1.35f, label.color)
            val values = sample(expr, g) ?: return@forEachIndexed
            val path = Path()
            var previous = Float.NaN
            for (i in values.indices) {
                val v = values[i]
                if (!v.isFinite() || v < g.yMin - 2 * dy || v > g.yMax + 2 * dy) {
                    previous = Float.NaN
                    continue
                }
                val x = plot.left + i.toFloat() / (values.size - 1) * plot.width()
                val y = py(v)
                if (previous.isNaN() || abs(y - previous) > plot.height() * .8f) {
                    path.moveTo(x, y)
                } else {
                    path.lineTo(x, y)
                    if (y in plot.top..plot.bottom) visible = true
                }
                previous = y
            }
            canvas.save()
            canvas.clipRect(plot)
            canvas.drawPath(path, line)
            canvas.restore()
        }
        val dot = paint(if (dark) 0xFFFFCF54.toInt() else 0xFF102944.toInt())
        val ring = paint(if (dark) 0xFF202735.toInt() else Color.WHITE)
        val occupied = mutableListOf<RectF>()
        for ((x, y) in g.markers) {
            if (x !in g.xMin..g.xMax || y !in g.yMin..g.yMax) continue
            val sx = px(x)
            val sy = py(y)
            canvas.drawCircle(sx, sy, unit * .45f, ring)
            canvas.drawCircle(sx, sy, unit * .31f, dot)
            if (occupied.size >= 12) continue
            val text = "(${number(x)}, ${number(y)})"
            val w = label.measureText(text) + unit
            if (w > plot.width()) continue
            val left = (sx + unit * .5f).coerceAtMost(plot.right - w)
            val top = if (sy - 2 * unit < plot.top) sy + unit * .6f else sy - 2 * unit
            val bounds = RectF(left, top, left + w, top + unit * 1.5f)
            if (occupied.any { RectF.intersects(it, bounds) }) continue
            occupied.add(bounds)
            canvas.drawRoundRect(bounds, 6f, 6f, ring)
            canvas.drawText(text, left + unit * .5f, top + unit * 1.1f, label)
        }
        if (!visible) canvas.drawText(if (indices.isEmpty()) "所有曲线已隐藏" else "当前范围未见曲线，请调整坐标范围", plot.left + unit, plot.centerY() - unit, label)
        canvas.restore()
    }
}
