package com.mathboard.nativeapp.storage

import java.io.File
import kotlinx.serialization.json.Json

internal class VersionHistoryStore(private val root:File) {
    private val dir = File(root,"history")
    fun list() = dir.listFiles().orEmpty().filter { it.name.matches(Regex("[0-9]{13}_(before_)?[a-f0-9]{12}[.]json")) }.sortedByDescending { it.name }
    private fun hashes(file:File):Collection<String> = synchronized(cache) {
        cache.getOrPut(file) { Json.decodeFromString<Manifest>(file.readText()).versions.values.toList() }
    }
    private companion object {
        val cache=object:LinkedHashMap<File,List<String>>(48,.75f,true) {
            override fun removeEldestEntry(eldest:MutableMap.MutableEntry<File,List<String>>?) = size>48
        }
    }
    private var retained:Set<String>? = null
    fun references(hash:String):Boolean {
        val all = retained ?: list().flatMap(::hashes).toSet()
            .also { retained=it }
        return hash in all
    }
    fun record(rollback:Boolean=false,incoming:Set<String> = emptySet()) {
        val source = File(root,"meta.json")
        dir.mkdirs()
        val suffix = digest(source.readBytes()).take(12)
        val existing = list()
        if(!rollback && existing.firstOrNull()?.name?.endsWith("_$suffix.json")==true) return
        val time = maxOf(System.currentTimeMillis(), (existing.firstOrNull()?.name?.substringBefore('_')?.toLongOrNull() ?: 0L)+1)
        val marker = if(rollback) "_before" else ""
        source.checkpoint(File(dir,"${time}${marker}_$suffix.json"))
        retained = null
        val expired = existing.drop(14)
        // An expired manifest may own pages that have long since left the normal GC queue.
        val candidates = expired.flatMap(::hashes)
        expired.forEach { it.delete() }
        val current = listOf(source,File(root,"previous.json")).filter(File::exists)
        if(candidates.isNotEmpty()) {
            val keep = current.flatMap { Json.decodeFromString<Manifest>(it.readText()).versions.values }.toSet()
            for(hash in candidates) if(hash.matches(Regex("[a-f0-9]{64}")) && hash !in incoming && hash !in keep && !references(hash))
                File(root,"pages/$hash.json").delete()
        }
    }
}
