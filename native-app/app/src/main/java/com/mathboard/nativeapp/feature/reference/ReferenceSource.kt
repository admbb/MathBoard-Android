package com.mathboard.nativeapp.feature.reference

import android.content.ContentResolver
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

internal val fullPage = NormalizedRegion(0f,0f,1f,1f)
internal data class SourcePage(val uri: Uri, val pdfIndex: Int? = null, val revision: Long = 0)
private val serial = Mutex()

internal suspend fun SourcePage.render(resolver: ContentResolver, edge: Int, area: NormalizedRegion = fullPage,
    export: Boolean = false, clean: Boolean = false): Bitmap = serial.withLock {
    withContext(Dispatchers.IO) {
        val raw = if (pdfIndex == null) exportReferenceImage(resolver, uri, area, edge)
        else requireNotNull(resolver.openFileDescriptor(uri,"r")).use { fd ->
            PdfRenderer(fd).use { pdf ->
                pdf.openPage(pdfIndex).use { p ->
                    val w = p.width * (area.right - area.left)
                    val h = p.height * (area.bottom - area.top)
                    val scale = minOf(edge / maxOf(w,h), if (export) 300f/72 else Float.MAX_VALUE)
                    Bitmap.createBitmap((w*scale).roundToInt().coerceAtLeast(1),
                        (h*scale).roundToInt().coerceAtLeast(1),Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        val m = Matrix().apply {
                            setTranslate(-area.left*p.width,-area.top*p.height)
                            postScale(scale,scale)
                        }
                        p.render(it,null,m,PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
            }
        }
        if (!clean) return@withContext raw
        val b = if (raw.isMutable) raw else raw.copy(Bitmap.Config.ARGB_8888,true)
        b.setHasAlpha(true)
        val row = IntArray(b.width)
        for (y in 0 until b.height) {
            ensureActive()
            b.getPixels(row,0,b.width,0,y,b.width,1)
            for (i in row.indices) {
                val c = row[i]
                val r = Color.red(c)
                val g = Color.green(c)
                val blue = Color.blue(c)
                val t = ((240 - minOf(r,g,blue))/56f).coerceIn(0f,1f)
                val a = t*t*(3-2*t)
                if (a >= 1f) continue
                fun channel(v: Int) = (255+(v-255)/a).coerceIn(0f,255f).toInt()
                row[i] = if (a <= .001f) 0 else Color.argb((Color.alpha(c)*a).toInt(),channel(r),channel(g),channel(blue))
            }
            b.setPixels(row,0,b.width,0,y,b.width,1)
        }
        b
    }
}
