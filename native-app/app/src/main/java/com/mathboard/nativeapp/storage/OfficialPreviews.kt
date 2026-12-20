package com.mathboard.nativeapp.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONArray

internal data class OfficialLibrary(
    val name: String, val description: String, val source: String,
    val preview: String?, val updated: String
) {
    companion object {
        private fun safe(path: String) = path.split('/').all { it.isNotBlank() && it != "." } &&
            listOf("..", "?", "#", ":", "%", "\\").none { it in path }

        fun parse(text: String): List<OfficialLibrary> {
            val rows = JSONArray(text)
            return (0 until rows.length()).mapNotNull { i ->
                val row = rows.optJSONObject(i) ?: return@mapNotNull null
                val source = row.optString("source")
                if (!safe(source) || !source.endsWith(".excalidrawlib", true)) return@mapNotNull null
                val image = row.optString("preview").takeIf {
                    safe(it) && it.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp")
                }
                OfficialLibrary(row.optString("name").ifBlank { source }, row.optString("description"),
                    source, image, row.optString("updated"))
            }.distinctBy { it.source }.also { require(it.isNotEmpty()) }
        }
    }
}

internal class OfficialPreviews(cache: File, private val fetch: (String, Boolean) -> ByteArray) {
    private val folder = File(cache, "official-previews")
    private val permits = Semaphore(3)
    private val thumbs = object : LruCache<String, Bitmap>(10 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    suspend fun load(item: OfficialLibrary, mirror: Boolean, full: Boolean): Bitmap = withContext(Dispatchers.IO) {
        val path = requireNotNull(item.preview)
        val key = digest((path + "|" + item.updated).encodeToByteArray())
        if (!full) thumbs.get(key)?.let { return@withContext it }
        permits.withPermit {
            ensureActive()
            val file = File(folder, key)
            val edge = if (full) 2048 else 512
            val cached = if (file.isFile) runCatching { decode(file.readBytes(), edge) }.getOrNull() else null
            val result = cached ?: run {
                val bytes = fetch(path, mirror)
                val image = decode(bytes, edge)
                runCatching { save(file, bytes) }
                image
            }
            if (!full) thumbs.put(key, result)
            result
        }
    }

    @Synchronized private fun save(file: File, bytes: ByteArray) {
        file.publish(bytes)
        val files = folder.listFiles().orEmpty()
        var used = files.sumOf { it.length() }
        for (old in files.sortedBy { it.lastModified() }) {
            if (used <= 48L * 1024 * 1024) break
            val length = old.length()
            if (old.delete()) used -= length
        }
    }

    private fun decode(bytes: ByteArray, edge: Int): Bitmap {
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true; inSampleSize = 1 }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val longest = maxOf(opts.outWidth, opts.outHeight)
        require(longest in 1..32768 && minOf(opts.outWidth, opts.outHeight) > 0)
        while (longest / opts.inSampleSize > edge) opts.inSampleSize *= 2
        opts.inJustDecodeBounds = false
        return requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts))
    }
}
