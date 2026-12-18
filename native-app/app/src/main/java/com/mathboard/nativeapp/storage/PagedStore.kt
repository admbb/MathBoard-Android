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
private fun digest(data:ByteArray) = MessageDigest.getInstance("SHA-256").digest(data).toHexString()
private fun File.publish(bytes:ByteArray) {
    val parent = requireNotNull(parentFile)
    parent.mkdirs()
    val tmp = File.createTempFile("save-", ".tmp", parent)
    try {
        tmp.outputStream().use { it.write(bytes); it.fd.sync() }
        Files.move(tmp.toPath(), toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
    } finally { tmp.delete() }
}

internal class MediaBlobStore(private val root:File) {
    private val fields = mapOf("images" to "imageBase64", "videos" to "coverBase64", "geogebras" to "previewBase64")

    private fun convert(page:JsonObject, encode:Boolean, pack:JSONObject?):JsonObject {
        val out = page.toMutableMap()
        for ((group, field) in fields) {
            val cards = page[group]?.jsonArray ?: continue
            out[group] = JsonArray(cards.map { value ->
                val card = value.jsonObject.toMutableMap()
                if (encode) {
                    val source = card[field]?.jsonPrimitive?.content.orEmpty()
                    if (source.isNotEmpty()) {
                        val bytes = Base64.getDecoder().decode(source.filterNot(Char::isWhitespace))
                        val key = digest(bytes)
                        val file = File(root,key)
                        if (pack != null) pack.put(key, source)
                        else if (!file.exists() || digest(file.readBytes()) != key) file.publish(bytes)
                        card.remove(field)
                        card["blobKey"] = JsonPrimitive(key)
                    }
                } else {
                    card.remove("blobKey")?.jsonPrimitive?.content?.let { key ->
                        require(digestPattern.matches(key))
                        val bytes = if (pack == null) File(root,key).readBytes()
                            else Base64.getDecoder().decode(pack.getString(key).filterNot(Char::isWhitespace))
                        require(digest(bytes) == key) { "媒体校验失败" }
                        card[field] = JsonPrimitive(Base64.getEncoder().encodeToString(bytes))
                    }
                }
                JsonObject(card)
            })
        }
        return JsonObject(out)
    }

    fun encode(page:NotePage, pack:JSONObject? = null):JsonObject =
        convert(format.encodeToJsonElement(page).jsonObject,true,pack)
    fun decode(page:JsonObject, pack:JSONObject? = null):NotePage =
        format.decodeFromJsonElement(convert(page,false,pack))

    fun export(doc:NotebookDoc):JSONObject {
        val blobs = JSONObject()
        val meta = format.encodeToJsonElement(doc.copy(pages=mutableListOf())).jsonObject
        val body = JsonObject(meta + ("pages" to JsonArray(doc.pages.map { encode(it,blobs) })))
        return JSONObject(body.toString()).put("media_blobs",blobs).put("mathboardVersion",2)
    }

    fun import(json:JSONObject):NotebookDoc {
        if (!json.has("mathboardVersion")) return NotebookJson.fromJson(json)
        require(json.getInt("mathboardVersion") == 2)
        val blobs = json.getJSONObject("media_blobs")
        val meta = JSONObject()
        for (key in json.keys()) if (!key.endsWith("_blobs")) meta.put(key,json.get(key))
        val data = format.parseToJsonElement(meta.toString()).jsonObject
        val pages = data.getValue("pages").jsonArray.map { decode(it.jsonObject,blobs) }
        require(pages.isNotEmpty())
        return format.decodeFromJsonElement<NotebookDoc>(JsonObject(data - "pages"))
            .copy(pages=pages.toMutableList())
    }
}

@Serializable
private data class Manifest(val header:NotebookDoc, val versions:Map<String,String>,val schema:Int = 2)

/** Publish immutable page revisions before atomically moving the single commit point. */
internal class PagedStore(private val dir:File, private val media:MediaBlobStore) {
    private var last:NotebookDoc? = null
    private var committed:Manifest? = null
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
        if (!meta.exists() && !previous) return NotebookJson.fromJson(JSONObject(File(dir,id+".json").readText()))
        return read(root, manifest(meta))
    }

    private fun read(root:File, data:Manifest):NotebookDoc {
        val pages = data.versions.map { (id,hash) ->
            val bytes = revision(root,hash).readBytes()
            require(digest(bytes) == hash) { "页面校验失败" }
            media.decode(format.parseToJsonElement(bytes.decodeToString()).jsonObject).also { require(it.id == id) }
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
            if (hit != null && cached?.get(page.id) == page && revision(root,hit).exists()) {
                versions[page.id] = hit
                continue
            }
            val bytes = media.encode(page).toString().encodeToByteArray()
            val hash = digest(bytes)
            val file = revision(root,hash)
            if (!file.exists() || digest(file.readBytes()) != hash) file.publish(bytes)
            versions[page.id] = hash
        }
        require(versions.isNotEmpty())
        val next = Manifest(doc.copy(pages=mutableListOf()),versions)
        if (migrating) check(read(root,next) == doc) { "迁移验证失败，已保留原文件" }
        if (old != null) File(root,"previous.json").publish(meta.readBytes())
        meta.publish(format.encodeToString(next).encodeToByteArray())
        committed = next
        last = if (frozen) doc else doc.snapshot()
        if (migrating) legacy.delete()
        val keep = versions.values.toSet() + old?.versions?.values.orEmpty()
        if (old != null) {
            // Reclaim only revisions no longer used by either recovery point.
            File(root,"pages").listFiles()?.forEach {
                if (it.extension=="json" && it.nameWithoutExtension.matches(digestPattern) &&
                    it.nameWithoutExtension !in keep) it.delete()
            }
        }
    }
    fun retire(id:String) {
        val root = book(id)
        if (root.isDirectory) Files.move(root.toPath(),File(dir,".trash-"+java.util.UUID.randomUUID()).toPath(),ATOMIC_MOVE)
    }
}
