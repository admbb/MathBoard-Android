package com.mathboard.nativeapp.canvas

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_HEIGHT
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.A4_WIDTH
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.drawSingleStroke
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.pageRect
import com.mathboard.nativeapp.canvas.MathBoardCanvasView.Companion.renderPageToCanvas
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.InkStroke
import kotlin.math.max
import kotlin.math.min

internal class CanvasCapture(private val board: MathBoardCanvasView, private val cards: CardInteractionController) {
    private val width get() = board.width
    private val height get() = board.height
    private val pageBoundary get() = board.pageBoundary
    private val zoom get() = board.zoom
    private val offsetX get() = board.offsetX
    private val offsetY get() = board.offsetY
    private val referenceInset get() = board.referenceInset

    fun drawAudience(c:Canvas,w:Float,h:Float,policy:com.mathboard.nativeapp.feature.presentation.ViewportPolicy) {
        val a4 = pageBoundary != null
        val t = com.mathboard.nativeapp.feature.presentation.projectionTransform(A4_WIDTH,A4_HEIGHT,w,h,
            if(a4) policy else com.mathboard.nativeapp.feature.presentation.ViewportPolicy.FOLLOW_PRESENTER,
            ((width+referenceInset)/2f-offsetX)/zoom,(height/2f-offsetY)/zoom,zoom*minOf(w/width.coerceAtLeast(1),h/height.coerceAtLeast(1)))
        c.save()
        c.translate(t.translateX,t.translateY)
        c.scale(t.scale,t.scale)
        if(a4) c.clipRect(pageRect) else c.drawColor(board.doc.paperTheme.pageColor)
        renderPageToCanvas(c,board.viewPage(),board.doc.paperTheme,board.pdfBgBitmap,a4)
        board.activeStroke?.let { drawSingleStroke(c,it,null) }
        board.renderLaserTrail(c)
        c.restore()
    }

    fun exportCurrentPageBitmap(): Bitmap {
        val w = A4_WIDTH.toInt()
        val h = A4_HEIGHT.toInt()
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        renderPageToCanvas(c, board.viewPage(), board.doc.paperTheme, board.pdfBgBitmap, drawA4Bounds = true)
        return bmp
    }

    /** Chat never substitutes a page for a missing selection. Render off-page ink in world coordinates. */
    fun captureForAssistant(selectionOnly: Boolean): Bitmap? {
        if (!selectionOnly && board.doc.mode == CanvasMode.A4_PAGED) return exportCurrentPageBitmap()
        val bounds = if (selectionOnly) {
            RectF(cards.selectionBounds ?: return null).apply { inset(-12f, -12f) }
        } else {
            RectF(-offsetX / zoom, -offsetY / zoom, (width - offsetX) / zoom, (height - offsetY) / zoom)
        }
        if (bounds.isEmpty) return null
        val scale = min(3f, 1920f / max(bounds.width(), bounds.height()))
        val image = Bitmap.createBitmap((bounds.width() * scale).toInt().coerceAtLeast(1),
            (bounds.height() * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(image)
        canvas.drawColor(board.doc.paperTheme.pageColor)
        canvas.scale(scale, scale)
        canvas.translate(-bounds.left, -bounds.top)
        renderPageToCanvas(canvas, board.viewPage(), board.doc.paperTheme, board.pdfBgBitmap, board.doc.mode == CanvasMode.A4_PAGED)
        return image
    }

    /** Export selected region (if Lasso active) or full page for targeted OCR */
    fun exportSelectionOrPageBitmap(): Bitmap {
        val full = exportCurrentPageBitmap()
        val b = cards.selectionBounds ?: return full
        val pad = 24
        val left = (b.left.toInt() - pad).coerceIn(0, full.width - 2)
        val top = (b.top.toInt() - pad).coerceIn(0, full.height - 2)
        val w = (b.width().toInt() + pad * 2).coerceIn(2, full.width - left)
        val h = (b.height().toInt() + pad * 2).coerceIn(2, full.height - top)
        val cropped = Bitmap.createBitmap(full, left, top, w, h)
        if (full !== cropped) full.recycle()
        return cropped
    }

    /**
     * Render ONLY handwritten ink strokes (selected strokes, or all pen/pencil strokes when nothing
     * else is selected) as crisp black ink on pure white (#FFFFFF) with ZERO grid lines or dark-theme
     * tinting, tightly cropped with balanced padding. Dramatically improves both local Pix2Text-MFR
     * ONNX and online VLM formula OCR accuracy.
     */
    fun exportInkOnlyForOcrBitmap(): Bitmap {
        val page = board.viewPage()
        val strokes: List<InkStroke> = when {
            cards.selectedStrokeIds.isNotEmpty() -> page.strokes.filter { it.id in cards.selectedStrokeIds }
            cards.hasSelection() -> return exportSelectionOrPageBitmap()
            else -> cards.getSelectedOrRecentStrokes()
        }
        if (strokes.isEmpty()) return exportSelectionOrPageBitmap()

        var minX = Float.MAX_VALUE
        var minY = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var maxY = -Float.MAX_VALUE
        for (s in strokes) {
            val halfW = (s.width * 0.6f).coerceAtLeast(2f)
            for (pt in s.points) {
                if (pt.x - halfW < minX) minX = pt.x - halfW
                if (pt.y - halfW < minY) minY = pt.y - halfW
                if (pt.x + halfW > maxX) maxX = pt.x + halfW
                if (pt.y + halfW > maxY) maxY = pt.y + halfW
            }
        }
        if (pageBoundary != null) {
            minX = max(0f, minX)
            minY = max(0f, minY)
            maxX = min(A4_WIDTH, maxX)
            maxY = min(A4_HEIGHT, maxY)
        }
        if (!minX.isFinite() || maxX <= minX || maxY <= minY) return exportSelectionOrPageBitmap()

        val contentW = (maxX - minX).coerceAtLeast(12f)
        val contentH = (maxY - minY).coerceAtLeast(12f)
        val targetMaxSide = 960f
        val targetMinHeight = 140f
        val scale = minOf(
            targetMaxSide / maxOf(contentW, contentH),
            maxOf(1.5f, targetMinHeight / contentH)
        ).coerceIn(0.6f, 4.0f)

        val scaledW = contentW * scale
        val scaledH = contentH * scale
        val padX = (maxOf(scaledW, scaledH) * 0.10f).coerceIn(22f, 64f)
        val padY = (maxOf(scaledH * 0.16f, scaledW * 0.05f)).coerceIn(22f, 72f)
        val outW = (scaledW + padX * 2f).toInt().coerceIn(64, 1400)
        val outH = (scaledH + padY * 2f).toInt().coerceIn(64, 1400)

        val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        c.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            style = Paint.Style.FILL
        }

        val offX = padX - minX * scale
        val offY = padY - minY * scale
        if (pageBoundary != null) c.clipRect(offX, offY, offX + A4_WIDTH * scale, offY + A4_HEIGHT * scale)
        val path = Path()
        for (s in strokes) {
            val pts = s.points
            if (pts.isEmpty()) continue
            val strokeW = (s.width * scale).coerceIn(3.6f, 8.0f)
            paint.strokeWidth = strokeW
            if (pts.size == 1) {
                c.drawCircle(pts[0].x * scale + offX, pts[0].y * scale + offY, strokeW * 0.55f, dotPaint)
                continue
            }
            path.reset()
            var x0 = pts[0].x * scale + offX
            var y0 = pts[0].y * scale + offY
            path.moveTo(x0, y0)
            for (i in 1 until pts.size) {
                val x1 = pts[i].x * scale + offX
                val y1 = pts[i].y * scale + offY
                val midX = (x0 + x1) * 0.5f
                val midY = (y0 + y1) * 0.5f
                path.quadTo(x0, y0, midX, midY)
                x0 = x1
                y0 = y1
            }
            path.lineTo(x0, y0)
            c.drawPath(path, paint)
        }
        return bmp
    }
}
