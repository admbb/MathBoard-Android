package com.mathboard.nativeapp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.Base64
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 100% Pure Native 90Hz Interactive Dynamic Geometry & Parametric Function Studio
 * Styled with modern iOS 18 NotabilityModals, IosSegmentedControl, and SleekSliderView.
 */
object DynamicGeometryDialog {

    private enum class Template(val title: String) {
        QUADRATIC("二次函数"),
        TRIG("三角函数"),
        INSCRIBED_ANGLE("圆周角定理"),
        PARABOLA_FOCUS("抛物线焦准")
    }

    fun show(
        context: Context,
        dark: Boolean = false,
        onInsertSnapshot: (base64Png: String, width: Float, height: Float) -> Unit
    ) {
        val d = context.resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        lateinit var stageView: DynamicGeoCanvas

        NotabilityModals.showModal(
            context = context,
            dark = dark,
            title = "原生动态几何实验室",
            subtitle = "90Hz 纯原生实时滑块 · 一键插入高清图到画布",
            widthDp = 560,
            bodyBuilder = { _, body ->
                stageView = DynamicGeoCanvas(context).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        dp(260)
                    ).apply { topMargin = dp(10); bottomMargin = dp(8) }
                }

                val infoText = TextView(context).apply {
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                    setTypeface(null, Typeface.BOLD)
                    setTextColor(NotabilityTokens.accent(dark))
                    setPadding(dp(12), dp(8), dp(12), dp(8))
                    background = NotabilityTokens.pillBg(NotabilityTokens.accentTint(dark), Color.TRANSPARENT, 10f * d, 0)
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(8) }
                }

                val sliderLabels = Array(3) {
                    TextView(context).apply {
                        setTextColor(NotabilityTokens.label2(dark))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                        setTypeface(null, Typeface.BOLD)
                        setPadding(dp(4), dp(2), 0, 0)
                    }
                }
                val sliders = Array(3) { idx ->
                    SleekSliderView(context).apply {
                        minVal = -4f
                        maxVal = 4f
                        value = stageView.params[idx]
                        darkTheme = dark
                        onValueChanged = { v ->
                            stageView.setParam(idx, v)
                            infoText.text = stageView.describeState()
                            sliderLabels[idx].text = stageView.paramLabel(idx)
                        }
                    }
                }

                fun syncLabels() {
                    for (i in 0..2) {
                        sliderLabels[i].text = stageView.paramLabel(i)
                        sliders[i].value = stageView.params[i]
                    }
                    infoText.text = stageView.describeState()
                }

                val seg = IosSegmentedControl(
                    context = context,
                    options = Template.values().map { it.title },
                    dark = dark,
                    initialIndex = 0
                ) { idx ->
                    stageView.setTemplate(Template.values()[idx])
                    syncLabels()
                }

                syncLabels()
                body.addView(seg)
                body.addView(stageView)
                body.addView(infoText)
                for (i in 0..2) {
                    body.addView(sliderLabels[i])
                    body.addView(sliders[i])
                }
            },
            actionsBuilder = { dialog, bar ->
                bar.addView(NotabilityModals.createSecondaryButton(context, dark, "关闭") { dialog.dismiss() })
                bar.addView(NotabilityModals.createPrimaryButton(context, "插入画面到笔记") {
                    val bmp = stageView.exportSnapshotBitmap(720, 460)
                    val baos = ByteArrayOutputStream()
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, baos)
                    bmp.recycle()
                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    onInsertSnapshot(b64, 540f, 345f)
                    dialog.dismiss()
                })
            }
        )
    }

    private class DynamicGeoCanvas(context: Context) : View(context) {
        private var template: Template = Template.QUADRATIC
        val params = floatArrayOf(1.0f, 0.0f, -1.0f)

        private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#E5E7EB"); strokeWidth = 1.2f }
        private val axisPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#374151"); strokeWidth = 2.4f }
        private val curvePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#0071EC"); strokeWidth = 4f; style = Paint.Style.STROKE }
        private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626"); strokeWidth = 3f; style = Paint.Style.STROKE }
        private val dashedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#146C43"); strokeWidth = 2.4f; style = Paint.Style.STROKE
            pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f)
        }
        private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#DC2626"); style = Paint.Style.FILL }
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#1C1C1E"); textSize = 26f }

        fun setTemplate(t: Template) {
            template = t
            when (t) {
                Template.QUADRATIC -> { params[0] = 1f; params[1] = 0f; params[2] = -1f }
                Template.TRIG -> { params[0] = 2f; params[1] = 1.2f; params[2] = 0f }
                Template.INSCRIBED_ANGLE -> { params[0] = 1.0f; params[1] = -0.8f; params[2] = 1.6f }
                Template.PARABOLA_FOCUS -> { params[0] = 1.5f; params[1] = 1.2f; params[2] = 0f }
            }
            invalidate()
        }

        fun setParam(idx: Int, v: Float) {
            params[idx] = v
            invalidate()
        }

        fun paramLabel(idx: Int): String = when (template) {
            Template.QUADRATIC -> listOf("a = ${"%.2f".format(params[0])}", "b = ${"%.2f".format(params[1])}", "c = ${"%.2f".format(params[2])}")[idx]
            Template.TRIG -> listOf("振幅 A = ${"%.2f".format(params[0])}", "角频率 ω = ${"%.2f".format(params[1])}", "初相 φ = ${"%.2f".format(params[2])}")[idx]
            Template.INSCRIBED_ANGLE -> listOf("动点 P 角度", "弦端点 A 角度", "弦端点 B 角度")[idx]
            Template.PARABOLA_FOCUS -> listOf("焦参数 p = ${"%.2f".format(params[0].coerceAtLeast(0.3f))}", "动点 P 纵坐标", "辅助网格缩放")[idx]
        }

        fun describeState(): String = when (template) {
            Template.QUADRATIC -> {
                val a = if (kotlin.math.abs(params[0]) < 0.05f) 0.05f else params[0]
                val vx = -params[1] / (2f * a)
                val vy = a * vx * vx + params[1] * vx + params[2]
                val delta = params[1] * params[1] - 4f * a * params[2]
                "顶点 (${"%.2f".format(vx)}, ${"%.2f".format(vy)})   对称轴 x = ${"%.2f".format(vx)}   Δ = ${"%.2f".format(delta)}"
            }
            Template.TRIG -> {
                val w = kotlin.math.abs(params[1]).coerceAtLeast(0.1f)
                "y = ${"%.2f".format(params[0])}·sin(${"%.2f".format(w)}x + ${"%.2f".format(params[2])})   周期 T = ${"%.2f".format(2 * PI / w)}"
            }
            Template.INSCRIBED_ANGLE -> "同弧所对圆周角 ∠APB = ½ 圆心角 ∠AOB（拖动滑块实时验证）"
            Template.PARABOLA_FOCUS -> {
                val p = params[0].coerceAtLeast(0.3f)
                "y² = ${"%.2f".format(2f * p)}x   焦点 F(${"%.2f".format(p / 2f)}, 0)   准线 x = -${"%.2f".format(p / 2f)}"
            }
        }

        fun exportSnapshotBitmap(w: Int, h: Int): Bitmap {
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            drawScene(c, w.toFloat(), h.toFloat())
            return bmp
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            drawScene(canvas, width.toFloat(), height.toFloat())
        }

        private fun drawScene(canvas: Canvas, w: Float, h: Float) {
            canvas.drawColor(Color.WHITE)
            val cx = w / 2f
            val cy = h / 2f
            val unit = (minOf(w, h) / 10f).coerceAtLeast(24f)

            var gx = cx % unit
            while (gx < w) { canvas.drawLine(gx, 0f, gx, h, gridPaint); gx += unit }
            var gy = cy % unit
            while (gy < h) { canvas.drawLine(0f, gy, w, gy, gridPaint); gy += unit }
            canvas.drawLine(0f, cy, w, cy, axisPaint)
            canvas.drawLine(cx, 0f, cx, h, axisPaint)

            when (template) {
                Template.QUADRATIC -> {
                    val a = params[0]; val b = params[1]; val c = params[2]
                    val path = Path()
                    var started = false
                    for (px in 0..w.toInt() step 3) {
                        val x = (px - cx) / unit
                        val y = a * x * x + b * x + c
                        val py = cy - y * unit
                        if (py in -h..2f * h) {
                            if (!started) { path.moveTo(px.toFloat(), py); started = true }
                            else path.lineTo(px.toFloat(), py)
                        } else started = false
                    }
                    canvas.drawPath(path, curvePaint)
                    if (kotlin.math.abs(a) > 0.05f) {
                        val vx = -b / (2f * a)
                        val vy = a * vx * vx + b * vx + c
                        val svx = cx + vx * unit
                        val svy = cy - vy * unit
                        canvas.drawLine(svx, 0f, svx, h, dashedPaint)
                        canvas.drawCircle(svx, svy, 8f, dotPaint)
                    }
                }
                Template.TRIG -> {
                    val amp = params[0]; val wFreq = params[1]; val phi = params[2]
                    val path = Path()
                    for (px in 0..w.toInt() step 2) {
                        val x = (px - cx) / unit
                        val y = amp * sin((wFreq * x + phi).toDouble()).toFloat()
                        val py = cy - y * unit
                        if (px == 0) path.moveTo(px.toFloat(), py) else path.lineTo(px.toFloat(), py)
                    }
                    canvas.drawPath(path, curvePaint)
                }
                Template.INSCRIBED_ANGLE -> {
                    val r = unit * 3.4f
                    canvas.drawCircle(cx, cy, r, curvePaint)
                    val angP = params[0].toDouble() * 0.9 - PI / 2
                    val angA = params[1].toDouble() * 0.6 + PI * 0.72
                    val angB = params[2].toDouble() * 0.6 + PI * 0.28
                    val px = cx + (r * cos(angP)).toFloat(); val py = cy + (r * sin(angP)).toFloat()
                    val ax = cx + (r * cos(angA)).toFloat(); val ay = cy + (r * sin(angA)).toFloat()
                    val bx = cx + (r * cos(angB)).toFloat(); val by = cy + (r * sin(angB)).toFloat()
                    canvas.drawLine(cx, cy, ax, ay, dashedPaint)
                    canvas.drawLine(cx, cy, bx, by, dashedPaint)
                    canvas.drawLine(px, py, ax, ay, accentPaint)
                    canvas.drawLine(px, py, bx, by, accentPaint)
                    canvas.drawCircle(cx, cy, 7f, dotPaint); canvas.drawText("O", cx + 10f, cy - 8f, labelPaint)
                    canvas.drawCircle(px, py, 8f, dotPaint); canvas.drawText("P", px + 10f, py - 8f, labelPaint)
                    canvas.drawCircle(ax, ay, 7f, dotPaint); canvas.drawText("A", ax - 24f, ay + 24f, labelPaint)
                    canvas.drawCircle(bx, by, 7f, dotPaint); canvas.drawText("B", bx + 10f, by + 24f, labelPaint)
                }
                Template.PARABOLA_FOCUS -> {
                    val p = params[0].coerceAtLeast(0.3f)
                    val path = Path()
                    var started = false
                    for (pyIdx in 0..h.toInt() step 2) {
                        val y = (cy - pyIdx) / unit
                        val x = (y * y) / (2f * p)
                        val sx = cx + x * unit
                        if (sx in -w..2f * w) {
                            if (!started) { path.moveTo(sx, pyIdx.toFloat()); started = true }
                            else path.lineTo(sx, pyIdx.toFloat())
                        } else started = false
                    }
                    canvas.drawPath(path, curvePaint)
                    val fx = cx + (p / 2f) * unit
                    val dx = cx - (p / 2f) * unit
                    canvas.drawLine(dx, 0f, dx, h, dashedPaint)
                    canvas.drawCircle(fx, cy, 8f, dotPaint)
                    canvas.drawText("F", fx + 8f, cy - 10f, labelPaint)
                    val pyVal = params[1] * 0.9f
                    val pxVal = (pyVal * pyVal) / (2f * p)
                    val spx = cx + pxVal * unit
                    val spy = cy - pyVal * unit
                    canvas.drawLine(spx, spy, fx, cy, accentPaint)
                    canvas.drawLine(spx, spy, dx, spy, accentPaint)
                    canvas.drawCircle(spx, spy, 8f, dotPaint)
                    canvas.drawText("P", spx + 10f, spy - 8f, labelPaint)
                }
            }
        }
    }
}
