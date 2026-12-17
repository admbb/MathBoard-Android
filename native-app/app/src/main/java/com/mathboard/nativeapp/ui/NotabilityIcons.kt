package com.mathboard.nativeapp.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.MotionEvent
import android.view.View

/**
 * Exact Apple HIG / Notability-grade design tokens ported from src/design-system/tokens.css.
 */
object NotabilityTokens {
    fun surface(dark: Boolean) = if (dark) Color.parseColor("#1C1C1E") else Color.parseColor("#FFFFFF")
    fun grouped(dark: Boolean) = if (dark) Color.parseColor("#141416") else Color.parseColor("#F5F6F8")
    fun border(dark: Boolean) = if (dark) Color.argb(122, 84, 84, 88) else Color.argb(36, 60, 60, 67)
    fun label(dark: Boolean) = if (dark) Color.parseColor("#F5F5F7") else Color.parseColor("#1C1C1E")
    fun label2(dark: Boolean) = if (dark) Color.parseColor("#AEAEB2") else Color.parseColor("#515158")
    fun accent(dark: Boolean) = if (dark) Color.parseColor("#409CFF") else Color.parseColor("#0071EC")
    fun accentTint(dark: Boolean) = if (dark) Color.argb(56, 10, 132, 255) else Color.argb(32, 0, 113, 236)
    fun danger(dark: Boolean) = if (dark) Color.parseColor("#FF6961") else Color.parseColor("#C81E1E")
    fun success(dark: Boolean) = if (dark) Color.parseColor("#30D158") else Color.parseColor("#146C43")

    val curatedSwatches = listOf(
        Color.parseColor("#1C1C1E"),
        Color.parseColor("#475569"),
        Color.parseColor("#0055CC"),
        Color.parseColor("#0284C7"),
        Color.parseColor("#C81E1E"),
        Color.parseColor("#E11D48"),
        Color.parseColor("#EA580C"),
        Color.parseColor("#146C43"),
        Color.parseColor("#7C3AED"),
        Color.parseColor("#0F766E")
    )

    fun isLightColor(color: Int): Boolean {
        val lum = (0.2126 * Color.red(color) + 0.7152 * Color.green(color) + 0.0722 * Color.blue(color)) / 255.0
        return lum > 0.65
    }

    fun pillBg(fill: Int, stroke: Int, radiusPx: Float, strokePx: Int = 2): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = radiusPx
            setColor(fill)
            if (stroke != Color.TRANSPARENT && strokePx > 0) {
                setStroke(strokePx, stroke)
            }
        }
    }
}

enum class IconGlyph {
    GRIP, UNDO, REDO, PEN, PENCIL, HIGHLIGHTER, ERASER, LASSO, HAND, SHAPES, TEXT,
    SIGMA, SCAN, COMPASS, CALCULATOR, BOOK, SIDEBAR, PLUS, SPARKLES, FOCUS, MORE,
    STAR_OUTLINE, STAR_FILLED, CHEVRON_LEFT, CHEVRON_RIGHT, CHECK,
    LINE, ARROW, RECT, OVAL, TRIANGLE, AXES
}

/**
 * Pure-vector Lucide-style icon button with smooth Notability spring press feedback.
 */
class VectorIconButton(
    context: Context,
    var glyph: IconGlyph,
    private val iconSizeDp: Float = 18f,
    private val buttonSizeDp: Float = 38f
) : View(context) {

    var isSelectedState: Boolean = false
        set(value) {
            field = value
            updateBackground()
            invalidate()
        }

    var darkTheme: Boolean = false
        set(value) {
            field = value
            updateBackground()
            invalidate()
        }

    var tintOverride: Int? = null
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()

    init {
        isClickable = true
        isFocusable = true
        updateBackground()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (buttonSizeDp * density).toInt()
        setMeasuredDimension(s, s)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> animate().scaleX(0.90f).scaleY(0.90f).setDuration(75).start()
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                animate().scaleX(1f).scaleY(1f).setDuration(110).start()
        }
        return super.onTouchEvent(event)
    }

    private fun updateBackground() {
        background = if (isSelectedState) {
            NotabilityTokens.pillBg(
                fill = NotabilityTokens.accentTint(darkTheme),
                stroke = Color.TRANSPARENT,
                radiusPx = 12f * density,
                strokePx = 0
            )
        } else {
            null
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val color = tintOverride ?: if (isSelectedState) {
            NotabilityTokens.accent(darkTheme)
        } else {
            NotabilityTokens.label(darkTheme)
        }
        strokePaint.color = color
        strokePaint.strokeWidth = 1.85f * density
        fillPaint.color = color

        val sz = iconSizeDp * density
        val ox = (width - sz) * 0.5f
        val oy = (height - sz) * 0.5f
        canvas.save()
        canvas.translate(ox, oy)
        val u = sz / 24f // 24x24 Lucide viewBox coordinate unit

        path.reset()
        when (glyph) {
            IconGlyph.GRIP -> {
                for (r in listOf(6f, 12f, 18f)) {
                    canvas.drawCircle(9f * u, r * u, 1.4f * u, fillPaint)
                    canvas.drawCircle(15f * u, r * u, 1.4f * u, fillPaint)
                }
            }
            IconGlyph.UNDO -> {
                path.moveTo(9f * u, 14f * u); path.lineTo(4f * u, 9f * u); path.lineTo(9f * u, 4f * u)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(4f * u, 9f * u); path.lineTo(14.5f * u, 9f * u)
                path.cubicTo(19f * u, 9f * u, 20f * u, 12f * u, 20f * u, 14.5f * u)
                path.cubicTo(20f * u, 17f * u, 18f * u, 19.5f * u, 14.5f * u, 19.5f * u)
                path.lineTo(11f * u, 19.5f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.REDO -> {
                path.moveTo(15f * u, 14f * u); path.lineTo(20f * u, 9f * u); path.lineTo(15f * u, 4f * u)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(20f * u, 9f * u); path.lineTo(9.5f * u, 9f * u)
                path.cubicTo(5f * u, 9f * u, 4f * u, 12f * u, 4f * u, 14.5f * u)
                path.cubicTo(4f * u, 17f * u, 6f * u, 19.5f * u, 9.5f * u, 19.5f * u)
                path.lineTo(13f * u, 19.5f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.PEN -> {
                path.moveTo(12f * u, 19f * u); path.lineTo(19f * u, 12f * u); path.lineTo(22f * u, 15f * u)
                path.lineTo(15f * u, 22f * u); path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(18f * u, 13f * u); path.lineTo(16.5f * u, 5.5f * u); path.lineTo(2f * u, 2f * u)
                path.lineTo(5.5f * u, 16.5f * u); path.lineTo(13f * u, 18f * u)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(2f * u, 2f * u, 9.5f * u, 9.5f * u, strokePaint)
                canvas.drawCircle(11f * u, 11f * u, 1.8f * u, strokePaint)
            }
            IconGlyph.PENCIL -> {
                path.moveTo(17f * u, 3f * u); path.lineTo(21f * u, 7f * u); path.lineTo(8f * u, 20f * u)
                path.lineTo(3f * u, 21f * u); path.lineTo(4f * u, 16f * u); path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(14.5f * u, 5.5f * u, 18.5f * u, 9.5f * u, strokePaint)
            }
            IconGlyph.HIGHLIGHTER -> {
                path.moveTo(9f * u, 11f * u); path.lineTo(13f * u, 15f * u); path.lineTo(21f * u, 7f * u)
                path.lineTo(17f * u, 3f * u); path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(9f * u, 11f * u); path.lineTo(5f * u, 15f * u); path.lineTo(5f * u, 19f * u)
                path.lineTo(9f * u, 19f * u); path.lineTo(13f * u, 15f * u)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(3f * u, 21f * u, 21f * u, 21f * u, strokePaint)
            }
            IconGlyph.ERASER -> {
                path.moveTo(7f * u, 21f * u); path.lineTo(21f * u, 21f * u)
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(14f * u, 4f * u); path.lineTo(20f * u, 10f * u); path.lineTo(11f * u, 19f * u)
                path.lineTo(5f * u, 19f * u); path.lineTo(3f * u, 17f * u); path.lineTo(14f * u, 4f * u)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(8.5f * u, 10.5f * u, 14.5f * u, 16.5f * u, strokePaint)
            }
            IconGlyph.LASSO -> {
                canvas.drawOval(RectF(3f * u, 4f * u, 21f * u, 16f * u), strokePaint)
                canvas.drawCircle(7f * u, 16f * u, 2.2f * u, strokePaint)
                path.moveTo(7f * u, 18.2f * u); path.quadTo(9f * u, 21.5f * u, 13f * u, 20.5f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.HAND -> {
                canvas.drawLine(8f * u, 12f * u, 8f * u, 5f * u, strokePaint)
                canvas.drawLine(11.5f * u, 11f * u, 11.5f * u, 3.5f * u, strokePaint)
                canvas.drawLine(15f * u, 11.5f * u, 15f * u, 4.5f * u, strokePaint)
                canvas.drawLine(18.5f * u, 13f * u, 18.5f * u, 7.5f * u, strokePaint)
                path.moveTo(5f * u, 11f * u); path.lineTo(8f * u, 15f * u)
                path.lineTo(8f * u, 17.5f * u); path.quadTo(8f * u, 21f * u, 13.5f * u, 21f * u)
                path.quadTo(18.5f * u, 21f * u, 18.5f * u, 16f * u); path.lineTo(18.5f * u, 12.5f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.SHAPES -> {
                path.moveTo(8.5f * u, 3.5f * u); path.lineTo(13.5f * u, 11.5f * u); path.lineTo(3.5f * u, 11.5f * u); path.close()
                canvas.drawPath(path, strokePaint)
                canvas.drawRect(13.5f * u, 13.5f * u, 20.5f * u, 20.5f * u, strokePaint)
                canvas.drawCircle(7.5f * u, 17f * u, 3.5f * u, strokePaint)
            }
            IconGlyph.TEXT -> {
                canvas.drawLine(4f * u, 6f * u, 20f * u, 6f * u, strokePaint)
                canvas.drawLine(12f * u, 6f * u, 12f * u, 20f * u, strokePaint)
                canvas.drawLine(8.5f * u, 20f * u, 15.5f * u, 20f * u, strokePaint)
            }
            IconGlyph.SIGMA -> {
                path.moveTo(18f * u, 5f * u); path.lineTo(6f * u, 5f * u); path.lineTo(13f * u, 12f * u)
                path.lineTo(6f * u, 19f * u); path.lineTo(18f * u, 19f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.SCAN -> {
                path.moveTo(4f * u, 8f * u); path.lineTo(4f * u, 4f * u); path.lineTo(8f * u, 4f * u)
                path.moveTo(16f * u, 4f * u); path.lineTo(20f * u, 4f * u); path.lineTo(20f * u, 8f * u)
                path.moveTo(20f * u, 16f * u); path.lineTo(20f * u, 20f * u); path.lineTo(16f * u, 20f * u)
                path.moveTo(8f * u, 20f * u); path.lineTo(4f * u, 20f * u); path.lineTo(4f * u, 16f * u)
                canvas.drawPath(path, strokePaint)
                canvas.drawLine(5f * u, 12f * u, 19f * u, 12f * u, strokePaint)
            }
            IconGlyph.COMPASS -> {
                canvas.drawCircle(12f * u, 12f * u, 9f * u, strokePaint)
                path.moveTo(16.2f * u, 7.8f * u); path.lineTo(14.1f * u, 14.1f * u)
                path.lineTo(7.8f * u, 16.2f * u); path.lineTo(9.9f * u, 9.9f * u); path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.CALCULATOR -> {
                canvas.drawRoundRect(RectF(4.5f * u, 3f * u, 19.5f * u, 21f * u), 2.5f * u, 2.5f * u, strokePaint)
                canvas.drawRect(7.5f * u, 6f * u, 16.5f * u, 9.5f * u, strokePaint)
                for (rx in listOf(8.5f, 12f, 15.5f)) {
                    for (ry in listOf(13f, 17f)) {
                        canvas.drawCircle(rx * u, ry * u, 1.1f * u, fillPaint)
                    }
                }
            }
            IconGlyph.BOOK -> {
                path.moveTo(2f * u, 5f * u); path.lineTo(9f * u, 5f * u); path.quadTo(12f * u, 5f * u, 12f * u, 8f * u)
                path.lineTo(12f * u, 20f * u); path.quadTo(12f * u, 18f * u, 9f * u, 18f * u); path.lineTo(2f * u, 18f * u); path.close()
                canvas.drawPath(path, strokePaint)
                path.reset()
                path.moveTo(22f * u, 5f * u); path.lineTo(15f * u, 5f * u); path.quadTo(12f * u, 5f * u, 12f * u, 8f * u)
                path.lineTo(12f * u, 20f * u); path.quadTo(12f * u, 18f * u, 15f * u, 18f * u); path.lineTo(22f * u, 18f * u); path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.SIDEBAR -> {
                canvas.drawRoundRect(RectF(3f * u, 4f * u, 21f * u, 20f * u), 2.5f * u, 2.5f * u, strokePaint)
                canvas.drawLine(9.5f * u, 4f * u, 9.5f * u, 20f * u, strokePaint)
            }
            IconGlyph.PLUS -> {
                canvas.drawLine(12f * u, 5f * u, 12f * u, 19f * u, strokePaint)
                canvas.drawLine(5f * u, 12f * u, 19f * u, 12f * u, strokePaint)
            }
            IconGlyph.SPARKLES -> {
                path.moveTo(12f * u, 3f * u); path.quadTo(12.8f * u, 11.2f * u, 21f * u, 12f * u)
                path.quadTo(12.8f * u, 12.8f * u, 12f * u, 21f * u)
                path.quadTo(11.2f * u, 12.8f * u, 3f * u, 12f * u)
                path.quadTo(11.2f * u, 11.2f * u, 12f * u, 3f * u); path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.FOCUS -> {
                path.moveTo(8f * u, 4f * u); path.lineTo(4f * u, 4f * u); path.lineTo(4f * u, 8f * u)
                path.moveTo(16f * u, 4f * u); path.lineTo(20f * u, 4f * u); path.lineTo(20f * u, 8f * u)
                path.moveTo(20f * u, 16f * u); path.lineTo(20f * u, 20f * u); path.lineTo(16f * u, 20f * u)
                path.moveTo(8f * u, 20f * u); path.lineTo(4f * u, 20f * u); path.lineTo(4f * u, 16f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.MORE -> {
                canvas.drawCircle(6f * u, 12f * u, 1.6f * u, fillPaint)
                canvas.drawCircle(12f * u, 12f * u, 1.6f * u, fillPaint)
                canvas.drawCircle(18f * u, 12f * u, 1.6f * u, fillPaint)
            }
            IconGlyph.STAR_OUTLINE, IconGlyph.STAR_FILLED -> {
                path.moveTo(12f * u, 3f * u); path.lineTo(14.8f * u, 8.8f * u); path.lineTo(21f * u, 9.7f * u)
                path.lineTo(16.5f * u, 14.1f * u); path.lineTo(17.6f * u, 20.3f * u); path.lineTo(12f * u, 17.3f * u)
                path.lineTo(6.4f * u, 20.3f * u); path.lineTo(7.5f * u, 14.1f * u); path.lineTo(3f * u, 9.7f * u)
                path.lineTo(9.2f * u, 8.8f * u); path.close()
                if (glyph == IconGlyph.STAR_FILLED) canvas.drawPath(path, fillPaint)
                else canvas.drawPath(path, strokePaint)
            }
            IconGlyph.CHEVRON_LEFT -> {
                path.moveTo(15f * u, 6f * u); path.lineTo(9f * u, 12f * u); path.lineTo(15f * u, 18f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.CHEVRON_RIGHT -> {
                path.moveTo(9f * u, 6f * u); path.lineTo(15f * u, 12f * u); path.lineTo(9f * u, 18f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.CHECK -> {
                path.moveTo(5f * u, 12.5f * u); path.lineTo(10f * u, 17.5f * u); path.lineTo(19.5f * u, 7f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.LINE -> canvas.drawLine(4f * u, 20f * u, 20f * u, 4f * u, strokePaint)
            IconGlyph.ARROW -> {
                canvas.drawLine(4f * u, 20f * u, 19f * u, 5f * u, strokePaint)
                path.moveTo(12f * u, 5f * u); path.lineTo(19f * u, 5f * u); path.lineTo(19f * u, 12f * u)
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.RECT -> canvas.drawRoundRect(RectF(4f * u, 5.5f * u, 20f * u, 18.5f * u), 2f * u, 2f * u, strokePaint)
            IconGlyph.OVAL -> canvas.drawOval(RectF(3.5f * u, 5.5f * u, 20.5f * u, 18.5f * u), strokePaint)
            IconGlyph.TRIANGLE -> {
                path.moveTo(12f * u, 4f * u); path.lineTo(20.5f * u, 19f * u); path.lineTo(3.5f * u, 19f * u); path.close()
                canvas.drawPath(path, strokePaint)
            }
            IconGlyph.AXES -> {
                canvas.drawLine(4f * u, 18f * u, 20f * u, 18f * u, strokePaint)
                canvas.drawLine(6f * u, 20f * u, 6f * u, 4f * u, strokePaint)
                path.moveTo(8f * u, 15f * u); path.quadTo(13f * u, 6f * u, 19f * u, 8f * u)
                canvas.drawPath(path, strokePaint)
            }
        }
        canvas.restore()
    }
}

/**
 * Notability-style circular ink slot with crisp active ring & centered checkmark.
 */
class InkSlotView(
    context: Context,
    var inkColor: Int
) : View(context) {

    var isSlotActive: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    var darkTheme: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val checkPath = Path()

    init {
        isClickable = true
        isFocusable = true
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val s = (32f * density).toInt()
        setMeasuredDimension(s, s)
    }

    override fun onDraw(canvas: Canvas) {
        val cx = width * 0.5f
        val cy = height * 0.5f
        val r = 10.5f * density
        if (isSlotActive) {
            ringPaint.color = NotabilityTokens.accent(darkTheme)
            ringPaint.strokeWidth = 2.2f * density
            canvas.drawCircle(cx, cy, r + 3.2f * density, ringPaint)
        }
        fillPaint.color = inkColor
        canvas.drawCircle(cx, cy, r, fillPaint)
        ringPaint.color = NotabilityTokens.border(darkTheme)
        ringPaint.strokeWidth = 1f * density
        canvas.drawCircle(cx, cy, r, ringPaint)

        if (isSlotActive) {
            checkPaint.color = if (NotabilityTokens.isLightColor(inkColor)) Color.parseColor("#1C1C1E") else Color.WHITE
            checkPaint.strokeWidth = 2.2f * density
            checkPath.reset()
            checkPath.moveTo(cx - 4.2f * density, cy + 0.3f * density)
            checkPath.lineTo(cx - 1.1f * density, cy + 3.4f * density)
            checkPath.lineTo(cx + 4.8f * density, cy - 3.0f * density)
            canvas.drawPath(checkPath, checkPaint)
        }
    }
}
