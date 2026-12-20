package com.mathboard.nativeapp.canvas

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_HEIGHT
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_WIDTH
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.pageRect
import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.StrokePoint
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.canFill
import com.mathboard.nativeapp.model.isGeometry
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal object CanvasInkPainter {
    fun renderPageToCanvas(
        canvas: Canvas,
        page: NotePage,
        theme: PaperTheme,
        pdfBg: Bitmap?,
        drawA4Bounds: Boolean,
        drawMasks: Boolean = true
    ) {
        if (!drawA4Bounds) {
            renderAllContent(canvas, page, theme)
            if (drawMasks) page.tapes.forEach { drawTape(canvas,it) }
            return
        }
        val saved = canvas.save()
        try {
            canvas.clipRect(pageRect)
            val bgPaint = Paint().apply { color = theme.pageColor }
            canvas.drawRect(0f, 0f, A4_WIDTH, A4_HEIGHT, bgPaint)
            if (pdfBg != null && !pdfBg.isRecycled) {
                canvas.drawBitmap(pdfBg, null, RectF(0f, 0f, A4_WIDTH, A4_HEIGHT), null)
            } else {
                drawPaperTemplate(canvas, page.paperStyle, theme)
            }
            renderAllContent(canvas, page, theme)
            if (drawMasks) page.tapes.forEach { drawTape(canvas,it) }
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun drawPaperTemplate(canvas: Canvas, style: PaperStyle, theme: PaperTheme) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = theme.ruleColor; strokeWidth = 1.4f }
        when (style) {
            PaperStyle.BLANK -> Unit
            PaperStyle.LINED -> {
                var y = 120f; while (y < A4_HEIGHT - 80f) { canvas.drawLine(72f, y, A4_WIDTH - 72f, y, paint); y += 56f }
            }
            PaperStyle.GRID -> {
                val step = 48f
                var x = 64f; while (x <= A4_WIDTH - 64f) { canvas.drawLine(x, 64f, x, A4_HEIGHT - 64f, paint); x += step }
                var y = 64f; while (y <= A4_HEIGHT - 64f) { canvas.drawLine(64f, y, A4_WIDTH - 64f, y, paint); y += step }
            }
            PaperStyle.DOT -> {
                val step = 48f
                var x = 72f
                while (x <= A4_WIDTH - 72f) {
                    var y = 72f; while (y <= A4_HEIGHT - 72f) { canvas.drawCircle(x, y, 2.2f, paint); y += step }
                    x += step
                }
            }
            PaperStyle.CORNELL -> {
                canvas.drawLine(0f, 160f, A4_WIDTH, 160f, paint)
                canvas.drawLine(340f, 160f, 340f, A4_HEIGHT - 220f, paint)
                canvas.drawLine(0f, A4_HEIGHT - 220f, A4_WIDTH, A4_HEIGHT - 220f, paint)
                var y = 216f; while (y < A4_HEIGHT - 230f) { canvas.drawLine(356f, y, A4_WIDTH - 56f, y, paint); y += 52f }
            }
        }
    }

    /**
     * Procedural 64x64 paper-tooth graphite grain shader (cached once, zero per-frame allocations).
     * Lets fine paper pores show through pencil strokes so Pencil looks unmistakably like matte
     * graphite rather than liquid fountain-pen ink.
     */
    private val graphiteGrainShader: BitmapShader by lazy {
        val size = 64
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(size * size)
        var seed = 0x5EED1234
        for (y in 0 until size) {
            for (x in 0 until size) {
                seed = seed xor (seed shl 13)
                seed = seed xor (seed ushr 17)
                seed = seed xor (seed shl 5)
                val n1 = (seed and 0xFF)
                val ridge = ((x * 3 + y * 5) and 7) * 8
                val tooth = ((n1 * 3 + ridge) / 4).coerceIn(0, 255)
                val alpha = if (tooth < 52) tooth + 16 else (tooth + 62).coerceAtMost(255)
                pixels[y * size + x] = Color.argb(alpha, 255, 255, 255)
            }
        }
        bmp.setPixels(pixels, 0, size, 0, 0, size, size)
        BitmapShader(bmp, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
    }

    // Export may run concurrently with the presenter. Scratch objects belong to the rendering thread.
    private class StrokeBrush {
        val paint = Paint()
        val fill = Paint()
        val rect = RectF()
        val path = Path()
        private var dashUnit = 0f
        private var dash: DashPathEffect? = null
        fun dashed(unit: Float): DashPathEffect {
            if (unit != dashUnit) {
                dash = DashPathEffect(floatArrayOf(unit * 4, unit * 3), 0f)
                dashUnit = unit
            }
            return dash!!
        }
        private var tint = 0
        private var filter: PorterDuffColorFilter? = null
        fun graphite(color: Int): PorterDuffColorFilter {
            if (filter == null || tint != color) {
                filter = PorterDuffColorFilter(color, PorterDuff.Mode.SRC_IN)
                tint = color
            }
            return filter!!
        }
    }
    private val brushes = ThreadLocal.withInitial { StrokeBrush() }
    internal fun drawSingleStroke(canvas: Canvas, stroke: InkStroke, predicted: StrokePoint?, frontStart: Int? = null) {
        if (frontStart == null && predicted == null && JetpackInkMeshCache.draw(canvas, stroke)) return
        val brush = brushes.get()!!
        val pts = stroke.points
        if (pts.isEmpty()) return

        val paint = brush.paint.apply {
            reset()
            isAntiAlias = true
            color = stroke.color
            alpha = stroke.alpha
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
            strokeWidth = stroke.width
        }

        if (stroke.tool.isGeometry && pts.size >= 2) {
            drawGeometry(canvas, stroke, brush)
            return
        }
        if (pts.size == 1) {
            paint.style = Paint.Style.FILL
            if (stroke.tool == ToolType.PENCIL) {
                paint.shader = graphiteGrainShader
                paint.colorFilter = brush.graphite(stroke.color)
            }
            canvas.drawCircle(pts[0].x, pts[0].y, stroke.width * 0.5f, paint)
            return
        }

        if (stroke.tool == ToolType.HIGHLIGHTER) {
            paint.strokeCap = Paint.Cap.SQUARE
            val path = brush.path.apply { rewind(); moveTo(pts[0].x, pts[0].y) }
            for (i in 1 until pts.size) {
                val prev = pts[i - 1]; val cur = pts[i]
                path.quadTo(prev.x, prev.y, (prev.x + cur.x) / 2f, (prev.y + cur.y) / 2f)
            }
            val tail = predicted ?: pts.last()
            path.lineTo(tail.x, tail.y)
            canvas.drawPath(path, paint)
            return
        }

        // Authentic Graphite Pencil: paper-tooth grain texture + pressure darkness + S Pen tilt shading!
        if (stroke.tool == ToolType.PENCIL) {
            paint.shader = graphiteGrainShader
            paint.colorFilter = brush.graphite(stroke.color)
            val baseAlpha = stroke.alpha.coerceIn(70, 245)
            for (i in 1 until pts.size + (if (predicted == null) 0 else 1)) {
                val p0 = pts[i - 1]
                val p1 = pts.getOrNull(i) ?: predicted ?: break
                val pressure = ((p0.pressure + p1.pressure) * 0.5f).coerceIn(0.12f, 1f)
                val tilt = (p0.tilt + p1.tilt) * 0.5f
                paint.strokeWidth = Graphite.width(stroke.width, pressure, tilt)
                paint.alpha = Graphite.opacity(baseAlpha, pressure, tilt)
                canvas.drawLine(p0.x, p0.y, p1.x, p1.y, paint)
            }
            return
        }

        drawPen(canvas, stroke, predicted, frontStart, paint)
    }

    private fun drawGeometry(canvas: Canvas, stroke: InkStroke, brush: StrokeBrush) {
        val pts = stroke.points
        val paint = brush.paint
        val a = pts.first()
        val b = pts.last()
        if (stroke.dashed) {
            val unit = stroke.width.coerceAtLeast(2f)
            paint.pathEffect = brush.dashed(unit)
        }
        if (stroke.tool.canFill) {
            val rect = brush.rect.apply { set(min(a.x,b.x), min(a.y,b.y), max(a.x,b.x), max(a.y,b.y)) }
            val path = brush.path.apply {
                rewind()
                when (stroke.tool) {
                    ToolType.RECT -> addRect(rect, Path.Direction.CW)
                    ToolType.OVAL -> addOval(rect, Path.Direction.CW)
                    else -> {
                        moveTo(rect.centerX(), rect.top)
                        lineTo(rect.left, rect.bottom)
                        lineTo(rect.right, rect.bottom)
                        close()
                    }
                }
            }
            if (stroke.filled) {
                val fill = brush.fill.apply {
                    set(paint)
                    style = Paint.Style.FILL
                    pathEffect = null
                    alpha = stroke.alpha / 5
                }
                canvas.drawPath(path, fill)
            }
            canvas.drawPath(path, paint)
        } else {
            // The renderer, lasso and eraser share the exact same arrowheads and axes.
            for (edge in stroke.outlines()) {
                if (edge.size == 3) paint.pathEffect = null
                val path = brush.path.apply { rewind() }
                path.moveTo(edge.first().x, edge.first().y)
                for (i in 1 until edge.size) path.lineTo(edge[i].x, edge[i].y)
                canvas.drawPath(path, paint)
            }
        }
    }

    private fun drawPen(canvas: Canvas, stroke: InkStroke, predicted: StrokePoint?, frontStart: Int?, paint: Paint) {
        val pts = stroke.points
        // Crisp Liquid Ink Pen with distinct nib styles (FOUNTAIN / BALLPOINT / CALLIGRAPHY)
        val n = pts.size
        for (i in 1 until n) {
            val p0 = pts[i - 1]; val p1 = pts[i]
            val avgP = ((p0.pressure + p1.pressure) * 0.5f).coerceIn(0.15f, 1.0f)
            val dx = p1.x - p0.x
            val dy = p1.y - p0.y

            paint.strokeWidth = when (stroke.nibStyle) {
                PenNibStyle.BALLPOINT -> stroke.width * (0.86f + 0.24f * avgP)
                PenNibStyle.CALLIGRAPHY -> {
                    val angle = atan2(dy.toDouble(), dx.toDouble())
                    val nibFactor = abs(sin(angle - 0.70)).toFloat()
                    stroke.width * (0.34f + 1.32f * nibFactor) * (0.72f + 0.45f * avgP)
                }
                PenNibStyle.FOUNTAIN -> {
                    val dist = kotlin.math.sqrt(dx * dx + dy * dy)
                    val speedThin = (1f - (dist / 42f).coerceIn(0f, 0.28f))
                    val endTaper = when {
                        frontStart != null -> if (frontStart <= 1 && i == 1) 0.86f else 1f
                        i <= 2 && n > 6 -> 0.72f + 0.14f * i
                        i >= n - 2 && n > 6 -> 0.72f + 0.14f * (n - 1 - i)
                        else -> 1f
                    }
                    stroke.width * (0.32f + 1.18f * avgP) * speedThin * endTaper
                }
            }
            canvas.drawLine(p0.x, p0.y, p1.x, p1.y, paint)
        }
        if (predicted != null) {
            val last = pts.last()
            val avgP = last.pressure.coerceIn(0.15f, 1.0f)
            paint.strokeWidth = when (stroke.nibStyle) {
                PenNibStyle.BALLPOINT -> stroke.width * (0.86f + 0.24f * avgP)
                PenNibStyle.CALLIGRAPHY -> stroke.width * (0.65f + 0.65f * avgP)
                PenNibStyle.FOUNTAIN -> stroke.width * (0.32f + 1.18f * avgP)
            }
            canvas.drawLine(last.x, last.y, predicted.x, predicted.y, paint)
        }
    }
}

object Graphite {
    private fun slant(tilt: Float) = (tilt - 0.34f).coerceIn(0f, 1.06f)

    fun width(base: Float, pressure: Float, tilt: Float) =
        base * (0.62f + 0.58f * pressure) * (1f + slant(tilt) * 3.2f)

    fun opacity(alpha: Int, pressure: Float, tilt: Float) =
        (alpha * (0.48f + 0.52f * pressure) * (1f - slant(tilt) * 0.45f)).toInt().coerceIn(32, 245)
}
