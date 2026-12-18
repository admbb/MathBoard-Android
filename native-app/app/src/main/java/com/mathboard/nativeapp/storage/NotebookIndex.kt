package com.mathboard.nativeapp.storage

import java.nio.file.Files
import java.nio.file.StandardCopyOption
import com.mathboard.nativeapp.model.*
import org.json.JSONObject
import java.io.File

data class BookSummary(val id:String, val title:String, val subject:String, val mode:CanvasMode,
                       val cover:String, val count:Int, val updated:Long)

internal fun NotebookDoc.summary() = BookSummary(id,title,subject,mode,design.cover,pages.size,updatedAt)

/** Disposable metadata cache. Only changed or previously unseen files need parsing. */
internal class NotebookIndex(private val dir:File) {
    private val index = File(dir,"metadata/index.json")
    private var entries: JSONObject? = null

    private val saved = mutableMapOf<String,BookSummary>()
    @Synchronized
    fun updated(doc:NotebookDoc) {
        saved[doc.id] = doc.summary()
    }

    @Synchronized
    fun list(): List<BookSummary> {
        val old = entries ?: runCatching { JSONObject(index.readText()) }.getOrNull()
        val next = JSONObject()
        val files = requireNotNull(dir.listFiles { f -> f.extension=="json" })
        var changed = old?.length()!=files.size
        val books = files.mapNotNull { file ->
            val stamp = file.lastModified().toString()+"-"+file.length()
            val known = saved.remove(file.nameWithoutExtension)
            val cached = if (known == null) old?.optJSONObject(file.name) else null
            if (cached?.optString("stamp")==stamp) {
                val hit = runCatching {
                    BookSummary(file.nameWithoutExtension,cached.getString("title"),cached.getString("subject"),
                        CanvasMode.valueOf(cached.getString("mode")),cached.getString("cover"),
                        cached.getInt("count"),cached.getLong("updated"))
                }.getOrNull()
                if (hit != null) {
                    next.put(file.name,cached)
                    return@mapNotNull hit
                }
            }
            changed = true
            val book = known ?: runCatching { NotebookJson.fromJson(JSONObject(file.readText())).summary() }.getOrNull()
                ?: return@mapNotNull null
            next.put(file.name,JSONObject().put("stamp",stamp).put("title",book.title).put("subject",book.subject)
                .put("mode",book.mode.name).put("cover",book.cover).put("count",book.count).put("updated",book.updated))
            book
        }
        entries = next
        if (changed) runCatching {
            index.parentFile!!.mkdirs()
            val temp = File.createTempFile("index-", ".tmp", index.parentFile)
            try {
                temp.writeText(next.toString())
                Files.move(temp.toPath(), index.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { temp.delete() }
        }
        return books.sortedByDescending { it.updated }
    }
}
