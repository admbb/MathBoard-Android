package com.mathboard.nativeapp.canvas

import android.graphics.*
import android.util.Base64
import android.util.LruCache
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.*
import kotlin.math.*

private val bitmapFilterPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
private val bitmapCache = object : LruCache<String, Bitmap>(32 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}
private fun decodeCachedBitmap(key: String, b64: String): Bitmap? {
    if (b64.isBlank()) return null
    bitmapCache.get(key)?.let { if (!it.isRecycled) return it }
    return runCatching {
        val bytes = Base64.decode(b64, Base64.DEFAULT)
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        // A single large imported photo must not exhaust the heap or HWUI texture limit.
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 4096 ||
            options.outWidth.toLong() * options.outHeight / options.inSampleSize / options.inSampleSize > 6_000_000L) {
            options.inSampleSize *= 2
        }
        options.inJustDecodeBounds = false
        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (bmp != null) bitmapCache.put(key, bmp)
        bmp
    }.getOrNull()
}


internal fun cardScale(g: GeoGebraCard) = minOf(1f, g.width / 220f, g.height / 180f).coerceAtLeast(0f)

internal fun openRect(g: GeoGebraCard, out: RectF = RectF()): RectF {
    val scale = cardScale(g)
    val right = g.x + g.width
    val bottom = g.y + g.height
    out.set(right - 192 * scale, bottom - 56 * scale, right - 10 * scale, bottom - 10 * scale)
    return out
}

fun drawPageContent(canvas: Canvas, page: NotePage, theme: PaperTheme) {
    renderAllContent(canvas, page, theme)
}

internal fun renderAllContent(canvas: Canvas, page: NotePage, theme: PaperTheme) {
    // 1. Imported Images & Dynamic Geometry Snapshots
    val cardBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f; color = Color.parseColor("#94A3B8")
    }
    for (im in page.images) {
        if (im.isDeleted) continue
        val bmp = decodeCachedBitmap("img_${im.id}_${im.imageBase64.hashCode()}", im.imageBase64)
        val rect = RectF(im.x, im.y, im.x + im.width, im.y + im.height)
        if (bmp != null) canvas.drawBitmap(bmp, null, rect, null)
        canvas.drawRect(rect, cardBorder)
    }

    for (g in page.geogebras) {
        if (g.isDeleted) continue
        val r = RectF(g.x,g.y,g.x+g.width,g.y+g.height)
        val p = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        p.color = Color.WHITE
        canvas.drawRoundRect(r,18f,18f,p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 2f
        p.color = 0xffbfc5ea.toInt()
        canvas.drawRoundRect(r,18f,18f,p)
        canvas.save()
        canvas.clipRect(r)
        p.style = Paint.Style.FILL
        val scale = cardScale(g)
        p.textSize = 18f * scale
        val label = android.text.TextUtils.ellipsize(g.title, android.text.TextPaint(p),
            (r.width()-65*scale).coerceAtLeast(0f), android.text.TextUtils.TruncateAt.MIDDLE).toString()
        val badge = RectF(r.left+8*scale,r.top+6*scale,r.left+scale*49+p.measureText(label),r.top+34*scale)
        p.color = 0xffeef0ff.toInt()
        canvas.drawRoundRect(badge,14*scale,14*scale,p)
        p.color = 0xff464587.toInt()
        canvas.drawText("⬡",r.left+15*scale,r.top+26*scale,p)
        canvas.drawText(label,r.left+38*scale,r.top+26*scale,p)
        val bmp = decodeCachedBitmap("ggb_${g.ggbFileName}_${g.previewBase64.hashCode()}", g.previewBase64)
        if (bmp == null) canvas.drawText("GeoGebra",r.centerX()-50*scale,r.centerY(),p)
        else {
            val m = android.graphics.Matrix()
            m.setRectToRect(RectF(0f,0f,bmp.width.toFloat(),bmp.height.toFloat()),
                RectF(r.left+8*scale,r.top+36*scale,r.right-8*scale,r.bottom-58*scale),android.graphics.Matrix.ScaleToFit.CENTER)
            canvas.drawBitmap(bmp, m, bitmapFilterPaint)
        }
        canvas.restore()
    }
    // 2. Native Vector Function Graph Cards
    for (g in page.graphs) {
        if (g.isDeleted) continue
        FunctionPlot.draw(canvas, g, theme.isDark)
    }

    // 3. Native Video Note Cards (Bilibili / YouTube)
    for (v in page.videos) {
        if (v.isDeleted) continue
        drawVideoCard(canvas, v, theme)
    }

    // 4. Native LaTeX Formula Cards (NativeMathRenderer, supports Transparent & Custom Backgrounds)
    if (page.formulas.isNotEmpty()) {
        val bg = Paint(Paint.ANTI_ALIAS_FLAG)
        val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 1.6f; color = Color.parseColor("#CBD5E1")
        }
        val mathPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 34f }
        for (f in page.formulas) {
            if (f.isDeleted) continue
            mathPaint.textSize = f.fontSize
            val (mw, mh) = NativeMathRenderer.measureFormula(f.latex, f.fontSize, mathPaint)
            val rect = RectF(f.x, f.y, f.x + mw + 44f, f.y + mh + 30f)
            if (f.bgColor != Color.TRANSPARENT) {
                bg.color = f.bgColor
                canvas.drawRoundRect(rect, 14f, 14f, bg)
                canvas.drawRoundRect(rect, 14f, 14f, border)
                val lum = (0.299 * Color.red(f.bgColor) + 0.587 * Color.green(f.bgColor) + 0.114 * Color.blue(f.bgColor)) / 255.0
                mathPaint.color = if (lum < 0.45) Color.parseColor("#F8FAFC") else Color.parseColor("#0F172A")
            } else {
                mathPaint.color = if (theme.isDark) Color.parseColor("#F1F5F9") else Color.parseColor("#0F172A")
            }
            NativeMathRenderer.drawFormula(canvas, f.latex, f.x + 22f, f.y + 16f, f.fontSize, mathPaint)
        }
    }

    // 5. Native Text Cards
    for (t in page.texts) {
        if (t.isDeleted) continue
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (theme.isDark && t.color == Color.parseColor("#111827")) Color.WHITE else t.color
            textSize = t.fontSize
        }
        if (t.richMarkdown || t.width > 0f) {
            RichNoteCardRenderer.drawCard(canvas,t,theme,tp)
            continue
        }
        var y = t.y + t.fontSize
        for (line in t.text.split("\n")) {
            canvas.drawText(line, t.x, y, tp)
            y += t.fontSize * 1.35f
        }
    }

    // 6. All S Pen Ink Strokes & Shapes (rendered on top so you can annotate over graphs/videos/images!)
    for (s in page.strokes) {
        if (s.isDeleted) continue
        MathBoardCanvasView.drawSingleStroke(canvas, s, null)
    }
}

private fun drawVideoCard(canvas: Canvas, v: VideoCard, theme: PaperTheme) {
    val rect = RectF(v.x, v.y, v.x + v.width, v.y + v.height)
    val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (theme.isDark) Color.parseColor("#232935") else Color.WHITE
    }
    val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.4f; color = Color.parseColor("#EC4899")
    }
    canvas.drawRoundRect(rect, 14f, 14f, bg)
    canvas.drawRoundRect(rect, 14f, 14f, border)

    val thumbRect = RectF(v.x + 12f, v.y + 12f, v.x + v.width - 12f, v.y + v.height - 76f)
    val bmp = decodeCachedBitmap("vid_${v.id}_${v.coverBase64.hashCode()}", v.coverBase64)
    if (bmp != null) {
        canvas.drawBitmap(bmp, null, thumbRect, null)
    } else {
        val ph = Paint().apply { color = Color.parseColor("#1E293B") }
        canvas.drawRect(thumbRect, ph)
    }

    // Timestamp pill
    val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(210, 15, 23, 42) }
    canvas.drawRoundRect(RectF(thumbRect.left + 8f, thumbRect.bottom - 34f, thumbRect.left + 120f, thumbRect.bottom - 6f), 8f, 8f, badgePaint)
    val badgeText = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = 18f }
    canvas.drawText("▶ ${v.timestampNote}", thumbRect.left + 16f, thumbRect.bottom - 14f, badgeText)

    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (theme.isDark) Color.WHITE else Color.parseColor("#0F172A")
        textSize = 22f
    }
    val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#64748B"); textSize = 18f }
    val shortTitle = if (v.title.length > 22) v.title.take(22) + "…" else v.title
    canvas.drawText(shortTitle, v.x + 14f, v.y + v.height - 44f, titlePaint)
    canvas.drawText("${v.author.ifBlank { "视频笔记" }} · 抓手模式点击播放", v.x + 14f, v.y + v.height - 16f, subPaint)
}
