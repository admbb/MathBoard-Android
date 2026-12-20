package com.mathboard.nativeapp.ui

import android.graphics.Typeface
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.util.Base64
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

import androidx.compose.foundation.Canvas as Preview
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import com.mathboard.nativeapp.ui.gemini.GeminiComposeTheme
import com.mathboard.nativeapp.ui.gemini.GeminiTokens

object DynamicGeometryDialog {

    private enum class Template(val title: String) {
        QUADRATIC("二次函数"),
        TRIG("三角函数"),
        INSCRIBED_ANGLE("圆周角定理"),
        PARABOLA_FOCUS("抛物线焦准")
    }

    @Composable
    fun Content(dark: Boolean, dismiss: () -> Unit, insert: (String, Float, Float) -> Unit) {
        val stage = remember { DynamicGeoCanvas() }
        GeminiComposeTheme(darkTheme = dark) {
            Dialog(onDismissRequest = dismiss) {
                Surface(shape = GeminiTokens.SheetShape, color = MaterialTheme.colorScheme.surfaceContainerLow, border = GeminiTokens.FrameBorder, shadowElevation = GeminiTokens.WindowElevation) {
                    Column(Modifier.widthIn(max = 560.dp).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("原生动态几何", style = MaterialTheme.typography.titleLarge)
                        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                            Surface(shape = GeminiTokens.CardShape, color = MaterialTheme.colorScheme.surfaceContainer,
                                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                                Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Template.entries.forEach { t ->
                                        FilterChip(stage.template == t, { stage.selectTemplate(t) }, { Text(t.title) })
                                    }
                                }
                            }
                            Preview(Modifier.fillMaxWidth().aspectRatio(720f / 460f).clip(RoundedCornerShape(16.dp))
                                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp)).clipToBounds()) {
                                stage.drawScene(drawContext.canvas.nativeCanvas, size.width, size.height)
                            }
                            Text(stage.describeState(), color = MaterialTheme.colorScheme.primary)
                            repeat(3) { i ->
                                Text(stage.paramLabel(i))
                                Slider(stage.params[i], { stage.params[i] = it }, valueRange = -4f..4f)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End)) {
                            TextButton(dismiss) { Text("关闭") }
                            Button({
                                val bmp = stage.exportSnapshotBitmap(1440, 920)
                                val out = ByteArrayOutputStream()
                                try { check(bmp.compress(Bitmap.CompressFormat.PNG, 100, out)) }
                                finally { bmp.recycle() }
                                insert(Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP), 540f, 345f)
                                dismiss()
                            }) { Text("插入画面到笔记") }
                        }
                    }
                }
            }
        }
    }

    private class DynamicGeoCanvas {
        var template by mutableStateOf(Template.QUADRATIC)
        val params = mutableStateListOf(1.0f, 0.0f, -1.0f)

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

        fun selectTemplate(t: Template) {
            template = t
            when (t) {
                Template.QUADRATIC -> { params[0] = 1f; params[1] = 0f; params[2] = -1f }
                Template.TRIG -> { params[0] = 2f; params[1] = 1.2f; params[2] = 0f }
                Template.INSCRIBED_ANGLE -> { params[0] = 1.0f; params[1] = -0.8f; params[2] = 1.6f }
                Template.PARABOLA_FOCUS -> { params[0] = 1.5f; params[1] = 1.2f; params[2] = 0f }
            }
        }

        fun paramLabel(idx: Int): String = when (template) {
            Template.QUADRATIC -> listOf("a = ${"%.2f".format(params[0])}", "b = ${"%.2f".format(params[1])}", "c = ${"%.2f".format(params[2])}")[idx]
            Template.TRIG -> listOf("振幅 A = ${"%.2f".format(params[0])}", "角频率 ω = ${"%.2f".format(params[1])}", "初相 φ = ${"%.2f".format(params[2])}")[idx]
            Template.INSCRIBED_ANGLE -> listOf("动点 P 角度", "弦端点 A 角度", "弦端点 B 角度")[idx]
            Template.PARABOLA_FOCUS -> listOf("焦参数 p = ${"%.2f".format(params[0].coerceAtLeast(0.3f))}", "动点 P 纵坐标", "辅助网格缩放")[idx]
        }

        fun describeState(): String = when (template) {
            Template.QUADRATIC -> {
                val a = params[0]
                if (a == 0f) "a = 0，图像为直线" else {
                    val vx = -params[1] / (2f * a)
                    val vy = a * vx * vx + params[1] * vx + params[2]
                    val delta = params[1] * params[1] - 4f * a * params[2]
                    "顶点 (${"%.2f".format(vx)}, ${"%.2f".format(vy)})   对称轴 x = ${"%.2f".format(vx)}   Δ = ${"%.2f".format(delta)}"
                }
            }
            Template.TRIG -> {
                val w = params[1]
                if (w == 0f || params[0] == 0f) "函数为常数，无最小正周期" else
                "y = ${"%.2f".format(params[0])}·sin(${"%.2f".format(w)}x + ${"%.2f".format(params[2])})   周期 T = ${"%.2f".format(2 * PI / kotlin.math.abs(w))}"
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

        fun drawScene(canvas: Canvas, w: Float, h: Float) {
            canvas.drawColor(Color.WHITE)
            val cx = w / 2f
            val cy = h / 2f
            val unit = (minOf(w, h) / 10f).coerceAtLeast(1f) *
                if (template == Template.PARABOLA_FOCUS) 1f + params[2] / 8f else 1f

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
