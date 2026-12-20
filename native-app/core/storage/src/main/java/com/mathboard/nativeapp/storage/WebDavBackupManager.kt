package com.mathboard.nativeapp.storage

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mathboard.nativeapp.network.*
import com.mathboard.nativeapp.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.*
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import java.text.SimpleDateFormat
import java.util.*

data class DavSettings(val url:String="", val user:String="",val password:String="",
    val auto:Boolean=false,val wifi:Boolean=true)

class WebDavBackupManager(
    private val app: Context,
    private val repo: NotebookRepository,
    private val http: okhttp3.OkHttpClient,
    credentials: () -> PreferenceBank.Section
) : NotebookChangeSink {
    private val scope = CoroutineScope(SupervisorJob()+Dispatchers.IO)
    private companion object { val lock = Mutex() }
    private val pending = mutableMapOf<String,Job>()
    private val prefs by lazy(credentials)
    private fun DavSettings.client() = WebDavClient(url, user, password, http)
    fun testConnection(settings: DavSettings) { settings.client().list("") }
    fun settings() = DavSettings(prefs.getString("url","").orEmpty(),prefs.getString("user","").orEmpty(),
        prefs.getString("password","").orEmpty(),prefs.getBoolean("auto",false),prefs.getBoolean("wifi",true))
    fun configure(s:DavSettings) {
        if(s.url.isNotBlank() || s.auto) s.client()
        prefs.edit().putString("url",s.url).putString("user",s.user).putString("password",s.password)
            .putBoolean("auto",s.auto).putBoolean("wifi",s.wifi).apply()
    }
    @Synchronized override fun changed(id:String) {
        pending.remove(id)?.cancel()
        pending[id] = scope.launch {
            delay(30_000)
            val task=coroutineContext.job
            synchronized(this@WebDavBackupManager) {
                if(pending[id]!==task) return@launch
                pending.remove(id)
            }
            automatic(id)
        }
    }
    @Synchronized fun background() {
        pending.forEach { (id,job)-> job.cancel(); scope.launch { automatic(id) } }
        pending.clear()
    }
    private suspend fun automatic(id:String) {
        runCatching {
            val s=settings()
            if(!s.auto || !File(app.filesDir,"mathboard_notebooks/$id/meta.json").isFile) return
            val cm=app.getSystemService(ConnectivityManager::class.java)
            if(s.wifi && cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)!=true) {
                changed(id)
                return
            }
            lock.withLock {
                if(settings()==s) archive.backup(id,s,s.client())
            }
        }.onFailure { android.util.Log.w("WebDAV","自动备份失败 "+it.javaClass.simpleName) }
    }
    private val archive = DavArchive(app.filesDir,repo::version)
    suspend fun backup(id:String):String = lock.withLock {
        val s=settings()
        archive.backup(id,s,s.client())
    }
    fun local(id:String) = archive.local(id)
    fun remote(id:String) = archive.remote(id,settings().client())
    suspend fun load(id:String,key:String,cloud:Boolean):NotebookDoc = lock.withLock {
        archive.load(id,key,if(cloud) settings().client() else null)
    }
    fun beforeRollback(id:String) = synchronized(repo) { archive.beforeRollback(id) }
}

class DavArchive(private val filesDir:File,private val version:(String,ByteArray)->NotebookDoc) {
    private fun root(id:String):File {
        require(id.matches(Regex("[a-zA-Z0-9_-]{1,128}")))
        return File(filesDir,"mathboard_notebooks/$id")
    }
    private val hash = Regex("[a-f0-9]{64}")
    private val name = Regex("[0-9]{13}_(conflict_)?[0-9a-f]{12}\\.json")
    private val format = Json { ignoreUnknownKeys=true }
    private fun files(meta:Manifest,root:File):Map<String,File> {
        val assets=linkedMapOf<String,File>()
        fun add(dir:String,key:String?) {
            if(key.isNullOrEmpty()) return
            if(dir=="mathboard_pdfs") require(key.matches(Regex("[a-zA-Z0-9_.-]+[.]pdf")))
            else require(key.matches(hash))
            assets["$dir/$key"]=File(filesDir,"$dir/$key")
        }
        val design=meta.header.design
        (design.imports+listOfNotNull(design.template,design.cover)).filter(hash::matches).forEach { add("notebook_art",it) }
        for(h in meta.versions.values) {
            require(h.matches(hash))
            val page=format.decodeFromString<NotePage>(File(root,"pages/$h.json").readText())
            add("mathboard_pdfs",page.pdfFileName)
            add("notebook_art",page.artwork)
            page.geogebras.forEach { add("mathboard_ggb",it.ggbFileName);add("mathboard_blobs",it.previewBase64) }
            page.images.forEach { add("mathboard_blobs",it.imageBase64) }
            page.videos.forEach { add("mathboard_blobs",it.coverBase64) }
        }
        return assets
    }
    private fun sha(file:File):String {
        val md=java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf=ByteArray(65536)
            while(true) {
                val n=input.read(buf)
                if(n<0) break
                md.update(buf,0,n)
            }
        }
        return md.digest().toHexString()
    }
    fun backup(id:String,s:DavSettings,dav:WebDavClient):String {
        val base="notebooks/$id"
        val root=root(id)
        val metaBytes=File(root,"meta.json").readBytes()
        val manifest=format.decodeFromString<Manifest>(metaBytes.decodeToString())
        val json=format.parseToJsonElement(metaBytes.decodeToString()).jsonObject
        val refs=JSONObject()
        val assets=files(manifest,root)
        val cache=File(root,"uploaded_hashes_"+digest((s.url+"\n"+s.user).encodeToByteArray()))
        val uploaded=if(cache.exists()) cache.readLines().toMutableSet() else mutableSetOf()
        listOf("blobs","notebooks",base,"$base/pages","$base/history").forEach { dav.mkdir(it) }
        val head="$base/manifest.json"
        val remote=dav.fetch(head)
        // Re-check the remote store when recovering from a reset or an independent writer.
        val last=File(root,cache.name+".last")
        val remoteHash=remote?.let { digest(it.first) }
        val trusted=if(last.isFile && last.readText()==remoteHash) uploaded.toSet() else emptySet()
        if(remote==null) uploaded.clear()
        var count=0
        fun upload(path:String,file:File,h:String) {
            if(path in uploaded && path in trusted) return
            if(!dav.exists(path)) {
                require(sha(file)==h)
                dav.put(path,file.asRequestBody())
                count++
            }
            uploaded.add(path)
        }
        for((key,file) in assets) {
            val h=if(key.startsWith("mathboard_pdfs/")) sha(file) else file.name
            refs.put(key,h)
            upload("blobs/$h",file,h)
        }
        for(h in manifest.versions.values) upload("$base/pages/$h.json",File(root,"pages/$h.json"),h)
        cache.publish(uploaded.joinToString("\n").encodeToByteArray())
        // JSONObject does not guarantee the insertion order of the page map.
        val payload=JsonObject(json+("assets" to format.parseToJsonElement(refs.toString()))).toString().encodeToByteArray()
        val localHash=digest(payload)
        val conflict=remoteHash!=null && remoteHash!=localHash && (!last.exists() || last.readText()!=remoteHash)
        val history="$base/history/"
        if(remoteHash!=localHash) {
            if(conflict) dav.put(history+System.currentTimeMillis()+"_conflict_"+remoteHash!!.take(12)+".json",remote!!.first.toRequestBody())
            val condition=if(remote==null) mapOf("If-None-Match" to "*") else {
                val etag=remote.second
                require(etag!=null && !etag.startsWith("W/")) { "服务器未提供强 ETag，已暂停覆盖以保护远端版本" }
                mapOf("If-Match" to etag)
            }
            dav.put(history+System.currentTimeMillis()+"_"+localHash.take(12)+".json",payload.toRequestBody())
            dav.put(head,payload.toRequestBody(),condition)
        }
        last.publish(localHash.encodeToByteArray())
        dav.list(history).filter { name.matches(it) && !it.contains("conflict") }.sortedDescending().drop(15).forEach { dav.remove(history+it) }
        return "备份完成 · 新增 $count 个数据块"+if(conflict) " · 已保留远端冲突副本" else ""
    }

    fun local(id:String) = VersionHistoryStore(root(id)).list().map { it.name }
    fun remote(id:String,dav:WebDavClient):List<String> {
        root(id)
        return dav.list("notebooks/$id/history/").filter(name::matches).sortedDescending()
    }
    fun load(id:String,key:String,dav:WebDavClient?):NotebookDoc {
        val root=root(id)
        if(dav==null) {
            require(key in local(id))
            val bytes=File(root,"history/$key").readBytes()
            require(digest(bytes).take(12)==key.removeSuffix(".json").substringAfterLast('_'))
            return version(id,bytes)
        }
        require(name.matches(key))
        val base="notebooks/$id"
        val bytes=requireNotNull(dav.fetch("$base/history/$key")).first
        require(digest(bytes).take(12)==key.removeSuffix(".json").substringAfterLast('_'))
        val meta=format.decodeFromString<Manifest>(bytes.decodeToString())
        require(meta.header.id==id && meta.versions.size in 1..10000)
        val refs=JSONObject(bytes.decodeToString()).getJSONObject("assets")
        fun obtain(file:File,path:String,h:String) {
            require(hash.matches(h))
            if(file.exists()) { require(sha(file)==h); return }
            file.parentFile!!.mkdirs()
            val tmp=File.createTempFile("dav",".part",file.parentFile)
            try {
                dav.download(path,tmp)
                check(sha(tmp)==h) { "下载内容校验失败" }
                Files.move(tmp.toPath(),file.toPath())
            } finally { tmp.delete() }
        }
        for(h in meta.versions.values) obtain(File(root,"pages/$h.json"),"$base/pages/$h.json",h)
        for((path,file) in files(meta,root)) {
            val h=refs.getString(path)
            require(file.name==h || path.startsWith("mathboard_pdfs/"))
            obtain(file,"blobs/$h",h)
        }
        return version(id,bytes)
    }
    fun beforeRollback(id:String) = VersionHistoryStore(root(id)).record(rollback=true)
}
