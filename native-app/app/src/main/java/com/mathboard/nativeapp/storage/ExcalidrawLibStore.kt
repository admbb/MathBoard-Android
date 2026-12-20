package com.mathboard.nativeapp.storage

import android.content.Context
import com.mathboard.nativeapp.network.SharedHttpClient
import okhttp3.Request
import org.json.*
import java.io.File
import java.util.UUID

internal data class LibraryItem(val name:String,val elements:JSONArray,val id:String=UUID.randomUUID().toString(),val tag:String="")

internal class ExcalidrawLibStore(private val ctx:Context) {
    private val root=File(ctx.filesDir,"excalidraw_libs")
    private val mine=File(root,"my_components.excalidrawlib")
    companion object {
        fun parse(text:String):List<LibraryItem> {
            val json=JSONTokener(text).nextValue()
            val items=if(json is JSONArray) json else (json as JSONObject).let {
                it.optJSONArray("libraryItems") ?: it.getJSONArray("library")
            }
            require(items.length() in 1..5000)
            if(items.optJSONObject(0)?.has("type")==true) return listOf(LibraryItem("导入的元件",items))
            return List(items.length()) { i->
                val obj=items.optJSONObject(i)
                val elements=obj?.getJSONArray("elements") ?: items.getJSONArray(i)
                LibraryItem(obj?.optString("name").orEmpty().ifBlank { "元件 ${i+1}" },elements,
                    obj?.optString("id").orEmpty().ifBlank { UUID.randomUUID().toString() },obj?.optString("tag").orEmpty())
            }
        }
    }
    fun personal()=if(mine.exists()) parse(mine.readText()) else emptyList()
    fun write(items:List<LibraryItem>) {
        if(items.isEmpty()) { check(mine.delete());return }
        val array=JSONArray()
        items.forEach { array.put(JSONObject().put("id",it.id).put("name",it.name).put("tag",it.tag)
            .put("elements",it.elements).put("status","unpublished").put("created",System.currentTimeMillis())) }
        mine.publish(JSONObject().put("type","excalidrawlib").put("version",2).put("libraryItems",array).toString().encodeToByteArray())
    }
    fun add(item:LibraryItem) = synchronized(ExcalidrawLibStore::class.java) { write(listOf(item)+personal()) }
    fun local()=ctx.assets.open("excalidraw_libs/math.excalidrawlib").bufferedReader().use { parse(it.readText()) } +
        root.listFiles().orEmpty().filter { it!=mine && it.extension=="excalidrawlib" }.flatMap { parse(it.readText()) }
    fun install(bytes:ByteArray) {
        parse(bytes.decodeToString())
        File(root,digest(bytes)+".excalidrawlib").publish(bytes)
    }
    private fun fetch(path:String,mirror:Boolean,limit:Int=16777216):ByteArray {
        require(!path.contains("..") && !path.contains('?') && !path.contains('#'))
        val bases=listOf("https://raw.githubusercontent.com/excalidraw/excalidraw-libraries/main/",
            "https://cdn.jsdelivr.net/gh/excalidraw/excalidraw-libraries@main/")
        for(url in if(mirror) bases.reversed() else bases) {
            try {
                SharedHttpClient.base.newCall(Request.Builder().url(url+path).build()).execute().use {
                    if(it.isSuccessful) return it.peekBody(limit.toLong()+1).bytes().also { bytes->require(bytes.size<=limit) }
                }
            } catch(_:java.io.IOException) { }
        }
        error("无法连接元件库")
    }
    private val directory = File(ctx.cacheDir, "official-libraries.json")
    fun catalog(mirror: Boolean): List<OfficialLibrary> {
        val bytes = fetch("libraries.json", mirror)
        val items = OfficialLibrary.parse(bytes.decodeToString())
        runCatching { directory.publish(bytes) }
        return items
    }
    fun cachedCatalog() = runCatching { OfficialLibrary.parse(directory.readText()) }.getOrDefault(emptyList())
    val previews = OfficialPreviews(ctx.cacheDir) { path, mirror -> fetch("libraries/$path", mirror, 6291456) }
    fun download(source:String,mirror:Boolean) = install(fetch("libraries/$source",mirror))
    fun export()=mine.readBytes()
}
