package com.mathboard.nativeapp.ink

import android.graphics.*
import com.mathboard.nativeapp.model.*
import kotlin.math.*

object InkRasterizer {
    fun fit(src: Bitmap, edge: Int): Bitmap {
        val scale = min(1f, edge.toFloat() / max(src.width, src.height))
        val out =
            Bitmap.createBitmap(
                max(1, (src.width * scale).roundToInt()),
                max(1, (src.height * scale).roundToInt()),
                Bitmap.Config.ARGB_8888,
            )
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(
                src,
                null,
                Rect(0, 0, out.width, out.height),
                Paint(Paint.FILTER_BITMAP_FLAG),
            )
        }
        return out
    }

    // Pad wide handwritten expressions before the fixed 384-square DeiT resize.
    fun forEncoder(source: Bitmap): Bitmap {
        val src = fit(source, 768)
        val height = max(src.height, src.width * 2 / 3)
        if (height == src.height) return src
        val out = Bitmap.createBitmap(src.width, height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply {
            drawColor(Color.WHITE)
            drawBitmap(src, 0f, (height - src.height) / 2f, null)
        }
        src.recycle()
        return out
    }

    fun render(input: List<InkStroke>, edge: Int = 768): Bitmap {
        val strokes =
            input.filter {
                (it.tool == ToolType.PEN || it.tool == ToolType.PENCIL) &&
                    it.points.isNotEmpty() &&
                    !it.isDeleted
            }
        require(strokes.isNotEmpty()) { "请先选中钢笔或铅笔笔迹" }
        var l = Float.MAX_VALUE
        var t = l
        var r = -l
        var b = -l
        for (s in strokes) for (p in s.points) {
            l = min(l, p.x - s.width / 2)
            r = max(r, p.x + s.width / 2)
            t = min(t, p.y - s.width / 2)
            b = max(b, p.y + s.width / 2)
        }
        val scale = (edge - 56f) / max(1f, max(r - l, b - t))
        val out =
            Bitmap.createBitmap(
                56 + ceil((r - l) * scale).toInt(),
                56 + ceil((b - t) * scale).toInt(),
                Bitmap.Config.ARGB_8888,
            )
        val canvas = Canvas(out)
        canvas.drawColor(Color.WHITE)
        val pen =
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = 0xff111827.toInt()
                style = Paint.Style.STROKE
                strokeCap = Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
            }
        val path = Path()
        for (stroke in strokes) {
            pen.strokeWidth = max(3.5f, stroke.width * scale)
            path.rewind()
            for ((i, p) in stroke.points.withIndex()) {
                val x = 28 + (p.x - l) * scale
                val y = 28 + (p.y - t) * scale
                if (stroke.points.size == 1) canvas.drawPoint(x, y, pen)
                else if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, pen)
        }
        return out
    }
}
