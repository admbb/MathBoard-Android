package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.*
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.security.MessageDigest
import java.util.Base64
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import org.json.JSONObject

private val format = Json { encodeDefaults = true; ignoreUnknownKeys = true }
private val digestPattern = Regex("[0-9a-f]{64}")
fun digest(data:ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).toHexString()
fun File.publish(bytes:ByteArray) {
    val parent = requireNotNull(parentFile)
    parent.mkdirs()
    val tmp = File.createTempFile("save-", ".tmp", parent)
    try {
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally { tmp.delete() }
}

// Link the previous immutable manifest without a second payload write or fsync.
// Filesystems without link support retain the atomic copy path.
fun File.checkpoint(target:File) {
    val tmp = File(parentFile,".checkpoint-"+java.util.UUID.randomUUID())
    try {
        Files.createLink(tmp.toPath(),toPath())
        Files.move(tmp.toPath(),target.toPath(),ATOMIC_MOVE,REPLACE_EXISTING)
    } catch (_:java.io.IOException) {
        target.publish(readBytes())
    } catch (_:UnsupportedOperationException) {
        target.publish(readBytes())
    } finally { tmp.delete() }
}

class MediaBlobStore(private val root:File, private val codec: InkPageCodec) {
    private fun mapMedia(page:NotePage, transform:(String)->String):NotePage = page.copy(
        images=page.images.mapTo(mutableListOf()) { it.copy(imageBase64=transform(it.imageBase64)) },
        videos=page.videos.mapTo(mutableListOf()) { it.copy(coverBase64=transform(it.coverBase64)) },
        geogebras=page.geogebras.mapTo(mutableListOf()) { it.copy(previewBase64=transform(it.previewBase64)) }
    )

    private fun externalize(page:NotePage,pack:JSONObject?=null) = mapMedia(codec.compact(page)) { source ->
        if (source.isEmpty()) return@mapMedia ""
        val bytes = Base64.getDecoder().decode(source.filterNot(Char::isWhitespace))
        val key = digest(bytes)
        val file = File(root,key)
        if (pack != null) pack.put(key,source)
        else if (!file.exists() || digest(file.readBytes()) != key) file.publish(bytes)
        key
    }

    fun bytes(page:NotePage):ByteArray = format.encodeToString(externalize(page)).encodeToByteArray()

    private fun hydrate(page:NotePage,pack:JSONObject?=null) = mapMedia(codec.expand(page)) { key ->
        if (key.isEmpty()) return@mapMedia ""
        require(digestPattern.matches(key))
        val bytes = if (pack == null) File(root,key).readBytes()
            else Base64.getDecoder().decode(pack.getString(key).filterNot(Char::isWhitespace))
        require(digest(bytes) == key) { "媒体校验失败" }
        Base64.getEncoder().encodeToString(bytes)
    }

    fun decode(bytes:ByteArray):NotePage = hydrate(format.decodeFromString<NotePage>(bytes.decodeToString()))

    fun export(doc:NotebookDoc):JSONObject {
        val blobs = JSONObject()
        val meta = format.encodeToJsonElement(doc.copy(pages=mutableListOf())).jsonObject
        val body = JsonObject(meta + ("pages" to JsonArray(doc.pages.map { format.encodeToJsonElement(externalize(it,blobs)) })))
        return JSONObject(body.toString()).put("media_blobs",blobs).put("mathboardVersion",2)
    }

    fun import(json:JSONObject):NotebookDoc {
        if (!json.has("mathboardVersion")) return NotebookJson.fromJson(json)
        require(json.getInt("mathboardVersion") == 2)
        val blobs = json.getJSONObject("media_blobs")
        val meta = JSONObject()
        for (key in json.keys()) if (!key.endsWith("_blobs") && key != "artworkData") meta.put(key,json.get(key))
        val data = format.parseToJsonElement(meta.toString()).jsonObject
        val pages = data.getValue("pages").jsonArray.map { hydrate(format.decodeFromJsonElement<NotePage>(it),blobs) }
        require(pages.isNotEmpty())
        return format.decodeFromJsonElement<NotebookDoc>(JsonObject(data - "pages"))
            .copy(pages=pages.toMutableList())
    }
}

@Serializable
data class Manifest(val header:NotebookDoc, val versions:Map<String,String>,val schema:Int = 2)

/** Publish immutable page revisions before atomically moving the single commit point. */
class PagedStore(private val dir:File, private val media:MediaBlobStore) {
    private var last:NotebookDoc? = null
    private var committed:Manifest? = null
    private var candidates:Set<String>? = null
    private fun book(id:String):File {
        require(id.matches(Regex("[A-Za-z0-9_-]{1,128}")) && id != "metadata")
        return File(dir,id)
    }
    private fun revision(root:File,hash:String):File {
        require(digestPattern.matches(hash))
        return File(root,"pages/"+hash+".json")
    }
    private fun manifest(file:File) = format.decodeFromString<Manifest>(file.readText()).also {
        require(it.schema == 2 && it.header.id == file.parentFile!!.name && it.versions.isNotEmpty())
    }
    fun summary(file:File):BookSummary = manifest(file).let { it.header.summary().copy(count=it.versions.size) }

    fun load(id:String, previous:Boolean=false):NotebookDoc {
        val root = book(id)
        val meta = File(root,if(previous) "previous.json" else "meta.json")
        if (!meta.exists() && !previous) {
            val legacy = NotebookJson.fromJson(JSONObject(File(dir,id+".json").readText()))
            committed = null
            last = null
            candidates = null
            return legacy
        }
        val current = manifest(meta)
        val doc = read(root, current)
        if (!previous) {
            // Publish only after every revision and media blob passed validation.
            // The caller may edit the returned page and its point list in place.
            val snapshot = doc.snapshot()
            committed = current
            last = snapshot
            candidates = null
        }
        return doc
    }

    fun version(id:String,bytes:ByteArray):NotebookDoc {
        val data = format.decodeFromString<Manifest>(bytes.decodeToString())
        require(data.schema==2 && data.header.id==id && data.versions.isNotEmpty())
        return read(book(id),data)
    }

    fun recoverCopy(id: String): NotebookDoc? {
        val previous = try {
            load(id, previous = true)
        } catch (_: Exception) {
            try {
                book(id) // validate before resolving legacy paths
                val backup = File(dir, "$id.legacy.bak")
                NotebookJson.fromJson(JSONObject(backup.readText())).also { require(it.id == id) }
            } catch (_: Exception) { return null }
        }
        return previous.copy(id = java.util.UUID.randomUUID().toString(), title = previous.title + "（恢复副本）")
    }

    private fun read(root:File, data:Manifest):NotebookDoc {
        val pages = data.versions.map { (id,hash) ->
            val bytes = revision(root,hash).readBytes()
            require(digest(bytes) == hash) { "页面校验失败" }
            media.decode(bytes).also { require(it.id == id) }
        }
        return data.header.copy(pages=pages.toMutableList())
    }

    fun save(doc:NotebookDoc, frozen:Boolean=false) {
        val root = book(doc.id)
        val meta = File(root,"meta.json")
        val legacy = File(dir,doc.id+".json")
        val old = if (meta.exists()) manifest(meta) else null
        val migrating = old == null && legacy.exists()
        if (migrating) {
            require(NotebookJson.fromJson(JSONObject(legacy.readText())).id == doc.id)
            File(dir,doc.id+".legacy.bak").publish(legacy.readBytes())
        }
        val cached = if (old != null && old == committed) last?.pages?.associateBy { it.id } else null
        val versions = linkedMapOf<String,String>()
        for (page in doc.pages) {
            require(page.id !in versions)
            val hit = old?.versions?.get(page.id)
            if (hit != null && cached?.get(page.id) == page) {
                versions[page.id] = hit
                continue
            }
            val bytes = media.bytes(page)
            val hash = digest(bytes)
            val file = revision(root,hash)
            if (!file.exists() || digest(file.readBytes()) != hash) file.publish(bytes)
            versions[page.id] = hash
        }
        require(versions.isNotEmpty())
        val next = Manifest(doc.copy(pages=mutableListOf()),versions)
        if (migrating) check(read(root,next) == doc) { "迁移验证失败，已保留原文件" }
        val history = VersionHistoryStore(root)
        if (old != null) {
            if (old != next) history.record(incoming=versions.values.toSet())
            meta.checkpoint(File(root,"previous.json"))
        }
        meta.publish(format.encodeToString(next).encodeToByteArray())
        val stale = if (old != null && old == committed) candidates else null
        candidates = old?.versions?.values?.toSet()?.minus(versions.values.toSet())
        committed = next
        last = if (frozen) doc else doc.snapshot()
        if (migrating) legacy.delete()
        val keep = versions.values.toSet() + old?.versions?.values.orEmpty()
        if (old != null) {
            // Reclaim only revisions no longer used by either recovery point.
            val obsolete = stale?.map { revision(root,it) } ?: File(root,"pages").listFiles()?.toList().orEmpty()
            obsolete.forEach {
                if (it.extension=="json" && it.nameWithoutExtension.matches(digestPattern) &&
                    it.nameWithoutExtension !in keep && !history.references(it.nameWithoutExtension)) it.delete()
            }
        }
    }
    fun retire(id:String) {
        val root = book(id)
        if (root.isDirectory) Files.move(root.toPath(),File(dir,".trash-"+java.util.UUID.randomUUID()).toPath(),ATOMIC_MOVE)
    }
}
