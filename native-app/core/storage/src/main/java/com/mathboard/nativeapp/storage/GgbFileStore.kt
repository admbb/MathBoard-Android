package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.NotebookDoc
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.Base64
import java.util.zip.ZipInputStream

/** Content-addressed immutable GeoGebra documents. */
class GgbFileStore(private val directory: File) {
    companion object {
        const val MAX_BYTES = 32 * 1024 * 1024
        private const val MAX_UNPACKED = 128L * 1024 * 1024
        private val keyPattern = Regex("[a-f0-9]{64}")
        private fun digest(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
            .digest(bytes).joinToString("") { "%02x".format(it) }
    }

    fun store(bytes: ByteArray, expected: String? = null): String {
        validate(bytes)
        val key = digest(bytes)
        require(expected == null || key == expected) { "GGB 文件校验失败" }
        check(directory.isDirectory || directory.mkdirs()) { "无法创建 GGB 存储目录" }
        val target = File(directory, key)
        if (target.exists()) {
            require(digest(target.readBytes()) == key) { "已有 GGB 文件校验失败" }
            return key
        }
        val temp = File.createTempFile("ggb-", ".tmp", directory)
        try {
            temp.outputStream().use { it.write(bytes); it.fd.sync() }
            check(temp.renameTo(target) || (target.exists() && digest(target.readBytes()) == key)) { "GGB 文件保存失败" }
        } finally { temp.delete() }
        return key
    }

    fun validate(bytes: ByteArray): String {
        require(bytes.size in 1..MAX_BYTES) { "GGB 文件大小超出限制" }
        return validateZip(bytes)
    }

    fun read(key: String): ByteArray {
        require(keyPattern.matches(key)) { "无效的 GGB 文件标识" }
        val file = File(directory, key)
        require(file.isFile && file.length() in 1..MAX_BYTES.toLong()) { "GGB 文件不存在或过大" }
        val bytes = file.readBytes()
        require(digest(bytes) == key) { "GGB 文件校验失败" }
        return bytes
    }

    /** A missing or undecodable thumbnail is represented by an empty preview. */
    fun previewBase64(bytes: ByteArray): String {
        val png = thumbnailBytes(bytes) ?: return ""
        return compressPreview(png)
    }

    fun compressPreview(png: ByteArray): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(png, 0, png.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return ""
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 2400 && sample < (1 shl 29)) sample *= 2
        return try {
            encodePreview(png, sample, 1600f)
        } catch (_: OutOfMemoryError) {
            try {
                encodePreview(png, sample * 2, 1024f)
            } catch (_: OutOfMemoryError) {
                // The construction remains usable even when no preview fits in memory.
                ""
            }
        }
    }

    private fun encodePreview(png: ByteArray, sample: Int, maxEdge: Float): String {
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(png, 0, png.size, options) ?: return ""
        var preview = decoded
        return try {
            val scale = minOf(1f, maxEdge / maxOf(decoded.width, decoded.height))
            if (scale < 1f) {
                preview = Bitmap.createScaledBitmap(
                    decoded,
                    (decoded.width * scale).toInt().coerceAtLeast(1),
                    (decoded.height * scale).toInt().coerceAtLeast(1),
                    true
                )
            }
            val out = ByteArrayOutputStream()
            check(preview.compress(Bitmap.CompressFormat.PNG, 100, out)) { "缩略图编码失败" }
            Base64.getEncoder().encodeToString(out.toByteArray())
        } finally {
            if (preview !== decoded) preview.recycle()
            decoded.recycle()
        }
    }

    fun thumbnailBytes(bytes: ByteArray): ByteArray? {
        require(bytes.size in 1..MAX_BYTES) { "GGB 文件大小超出限制" }
        validateZip(bytes)
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (!entry.isDirectory && entry.name == "geogebra_thumbnail.png") {
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    while (true) {
                        val n = zip.read(buffer)
                        if (n < 0) break
                        require(out.size() + n <= 8 * 1024 * 1024) { "GGB 缩略图过大" }
                        out.write(buffer, 0, n)
                    }
                    return out.toByteArray()
                }
                zip.closeEntry()
            }
        }
        return null
    }

    fun pack(doc: NotebookDoc, json: JSONObject): JSONObject {
        val blobs = JSONObject()
        doc.pages.flatMap { it.geogebras }.map { it.ggbFileName }.toSet().forEach { key ->
            blobs.put(key, Base64.getEncoder().encodeToString(read(key)))
        }
        return json.put("ggb_blobs", blobs)
    }

    fun restore(json: JSONObject) {
        val referenced = mutableSetOf<String>()
        val pages = json.optJSONArray("pages")
        for (i in 0 until (pages?.length() ?: 0)) {
            val cards = pages!!.getJSONObject(i).optJSONArray("geogebras") ?: continue
            for (j in 0 until cards.length()) referenced.add(cards.getJSONObject(j).getString("ggbFileName"))
        }
        val blobs = json.optJSONObject("ggb_blobs")
        require(referenced.isEmpty() || blobs != null) { "备份缺少 GGB 文件" }
        if (blobs == null) return
        referenced.forEach { key ->
            require(keyPattern.matches(key) && blobs.has(key)) { "备份缺少 GGB 文件" }
        }
        val keys = blobs.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            require(keyPattern.matches(key) && key in referenced) { "备份包含未引用的 GGB 文件" }
            val encoded = blobs.getString(key)
            require(encoded.length <= ((MAX_BYTES + 2) / 3) * 4) { "GGB 文件过大" }
            val bytes = Base64.getDecoder().decode(encoded)
            require(store(bytes, key) == key)
        }
    }

    // Keep recently staged files while imports and pending saves finish.
    fun pruneUnreferenced(keep: Set<String>, now: Long = System.currentTimeMillis()) {
        directory.listFiles()?.forEach { file ->
            if (file.isFile && keyPattern.matches(file.name) && file.name !in keep &&
                now - file.lastModified() > 24L * 3600 * 1000) file.delete()
        }
    }

    private fun validateZip(bytes: ByteArray): String {
        val header = ByteArrayOutputStream()
        require(bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4b.toByte()) { "无效的 GGB 文件" }
        var construction = false
        var count = 0
        var unpacked = 0L
        val buffer = ByteArray(8192)
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val name = entry.name.replace('\\', '/')
                require(!name.startsWith("/") && !name.split('/').contains("..") && !name.contains(':')) { "GGB 包含无效路径" }
                val isXml = name == "geogebra.xml" && !entry.isDirectory
                if (isXml) {
                    require(!construction) { "GGB 构造重复" }
                    construction = true
                }
                require(++count <= 4096) { "GGB 条目过多" }
                while (true) {
                    val n = zip.read(buffer)
                    if (n < 0) break
                    if (isXml && header.size() < 4096) header.write(buffer,0,minOf(n,4096-header.size()))
                    unpacked += n
                    require(unpacked <= MAX_UNPACKED) { "GGB 解压后过大" }
                }
                zip.closeEntry()
            }
        }
        require(construction) { "文件中没有 GeoGebra 构造" }
        val root = Regex("""^\uFEFF?\s*(?:<\?xml\s[^>]*>\s*)?(?:<!--(?:(?!-->).)*+-->\s*)*+<geogebra(?=[\s/>])([^>]*)>""",
            RegexOption.DOT_MATCHES_ALL).find(header.toString("UTF-8"))?.groupValues?.get(1)
            ?: throw IllegalArgumentException("无效的 GeoGebra 构造头")
        return Regex("""\bapp\s*=\s*["'](geometry|3d|graphing|classic)["']""")
            .find(root)?.groupValues?.get(1) ?: "graphing"
    }
}
