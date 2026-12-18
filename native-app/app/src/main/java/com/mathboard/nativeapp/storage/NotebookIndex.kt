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
internal fun notebookFiles(dir:File):Map<String,File> {
    val children = requireNotNull(dir.listFiles())
    val files = children.filter { it.isFile && it.extension=="json" }.associateBy { it.nameWithoutExtension }.toMutableMap()
    for (book in children) {
        val meta = File(book,"meta.json")
        if (!book.name.startsWith(".") && meta.isFile) files[book.name] = meta
    }
    return files
}

internal class NotebookIndex(private val dir:File, private val paged:PagedStore? = null) {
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
        val files = notebookFiles(dir)
        var changed = old?.length()!=files.size
        val books = files.mapNotNull { (id,file) ->
            val stamp = file.name + file.lastModified().toString()+"-"+file.length()
            val known = saved.remove(id)
            val cached = if (known == null) old?.optJSONObject(id) else null
            if (cached?.optString("stamp")==stamp) {
                val hit = runCatching {
                    BookSummary(id,cached.getString("title"),cached.getString("subject"),
                        CanvasMode.valueOf(cached.getString("mode")),cached.getString("cover"),
                        cached.getInt("count"),cached.getLong("updated"))
                }.getOrNull()
                if (hit != null) {
                    next.put(id,cached)
                    return@mapNotNull hit
                }
            }
            changed = true
            val book = known ?: runCatching { if (file.parentFile != dir) requireNotNull(paged).summary(file) else NotebookJson.fromJson(JSONObject(file.readText())).summary() }.getOrNull()
                ?: return@mapNotNull null
            next.put(id,JSONObject().put("stamp",stamp).put("title",book.title).put("subject",book.subject)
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
