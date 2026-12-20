package com.mathboard.nativeapp.storage

import android.content.Context
import android.graphics.*
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Base64
import com.mathboard.nativeapp.model.BookCover
import com.mathboard.nativeapp.model.NotebookDoc
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import kotlin.math.min
import kotlin.math.roundToInt

/** Immutable, content-addressed A4 backgrounds. A page stores only the key. */
class NotebookArtwork(context: Context) {
    private val resolver = context.contentResolver
    private val dir = File(context.filesDir, "notebook_art").apply { mkdirs() }
    private val cache = context.cacheDir

    private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it) }

    private fun store(bytes: ByteArray): String {
        val key = digest(bytes)
        val target = File(dir, key)
        if (!target.exists()) {
            val tmp = File.createTempFile("art", ".tmp", dir)
            try {
                tmp.writeBytes(bytes)
                check(tmp.renameTo(target) || target.exists()) { "无法保存底图" }
            } finally { tmp.delete() }
        }
        return key
    }

    fun importFile(uri: Uri): String {
        val file = File.createTempFile("import", ".tmp", cache)
        try {
            val input = requireNotNull(resolver.openInputStream(uri)) { "文件无法读取" }
            input.use { src ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(65536)
                    var total = 0L
                    while (true) {
                        val n = src.read(buffer)
                        if (n < 0) break
                        total += n
                        require(total <= 64L * 1024 * 1024) { "请选择小于 64 MB 的文件" }
                        out.write(buffer, 0, n)
                    }
                }
            }
            val page = Bitmap.createBitmap(1240, 1754, Bitmap.Config.ARGB_8888)
            page.eraseColor(Color.WHITE)
            val bounds = RectF(0f, 0f, 1240f, 1754f)
            fun fit(w: Int, h: Int) = Matrix().apply {
                setRectToRect(RectF(0f, 0f, w.toFloat(), h.toFloat()), bounds, Matrix.ScaleToFit.CENTER)
            }
            val pdf = file.inputStream().use { src -> val header = ByteArray(5); src.read(header) == 5 && String(header, Charsets.US_ASCII) == "%PDF-" }
            if (pdf) {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
                    PdfRenderer(fd).use { renderer ->
                        require(renderer.pageCount == 1) { "模板和封面仅支持单页 PDF" }
                        renderer.openPage(0).use {
                            it.render(page, null, fit(it.width, it.height), PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                }
            } else {
                val image = ImageDecoder.decodeBitmap(ImageDecoder.createSource(file)) { decoder, info, _ ->
                    val size = info.size
                    val factor = min(1f, min(1240f / size.width, 1754f / size.height))
                    decoder.setTargetSize((size.width * factor).roundToInt().coerceAtLeast(1),
                        (size.height * factor).roundToInt().coerceAtLeast(1))
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
                Canvas(page).drawBitmap(image, fit(image.width, image.height), Paint(Paint.FILTER_BITMAP_FLAG))
                image.recycle()
            }
            val bytes = ByteArrayOutputStream()
            check(page.compress(Bitmap.CompressFormat.JPEG, 95, bytes))
            page.recycle()
            return store(bytes.toByteArray())
        } finally { file.delete() }
    }

    fun load(key: String, width: Int = 1240): Bitmap? {
        val cover = BookCover.entries.find { it.name == key }
        if (cover != null) return coverBitmap(cover, width)
        if (!valid.matches(key)) return null
        val options = BitmapFactory.Options().apply {
            inSampleSize = Integer.highestOneBit((1240 / width).coerceAtLeast(1))
        }
        return BitmapFactory.decodeFile(File(dir, key).path, options)
    }

    fun pack(doc: NotebookDoc, json: JSONObject): JSONObject {
        val payload = JSONObject()
        val keys = doc.design.imports + doc.pages.mapNotNull { it.artwork } +
            listOfNotNull(doc.design.template, doc.design.cover)
        keys.toSet().filter(valid::matches).forEach { key ->
            payload.put(key, Base64.encodeToString(File(dir, key).readBytes(), Base64.NO_WRAP))
        }
        return json.put("artworkData", payload)
    }

    fun restore(json: JSONObject) {
        val data = json.optJSONObject("artworkData") ?: return
        for (key in data.keys()) {
            val bytes = Base64.decode(data.getString(key), Base64.DEFAULT)
            require(valid.matches(key) && digest(bytes) == key) { "底图校验失败" }
            val info = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, info)
            require(info.outWidth == 1240 && info.outHeight == 1754) { "底图尺寸无效" }
            store(bytes)
        }
    }

    companion object {
        private val valid = Regex("[a-f0-9]{64}")

        private fun coverBitmap(cover: BookCover, width: Int): Bitmap {
            val bitmap = Bitmap.createBitmap(width, (width * 1.4145f).roundToInt(), Bitmap.Config.ARGB_8888)
            val c = Canvas(bitmap)
            c.scale(width / 1240f, width / 1240f)
            c.drawColor(cover.base)
            val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = cover.accent }
            c.drawRect(62f, 0f, 72f, 1754f, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 5f
            c.save()
            repeat(12) {
                c.rotate(15f, 820f, 1210f)
                c.drawOval(260f, 930f, 1380f, 1490f, p)
            }
            c.restore()
            p.style = Paint.Style.FILL
            p.textSize = 114f
            p.typeface = Typeface.SERIF
            c.drawText("Mathematics", 164f, 350f, p)
            p.textSize = 50f
            c.drawText("数  学  笔  记", 170f, 462f, p)
            return bitmap
        }
    }
}
