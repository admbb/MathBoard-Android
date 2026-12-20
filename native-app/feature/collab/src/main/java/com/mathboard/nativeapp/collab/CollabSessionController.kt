package com.mathboard.nativeapp.collab

import android.graphics.*
import android.os.SystemClock
import androidx.compose.runtime.*
import com.mathboard.nativeapp.storage.NativePdfEngine
import com.mathboard.nativeapp.storage.NotebookRepository
import com.mathboard.nativeapp.storage.NotebookWrites
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.*
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.*
import kotlinx.serialization.json.*
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import com.mathboard.nativeapp.collab.host.CollabHostService

interface CollabWorkspace {
    val context: android.content.Context
    val comparing: Boolean
    val canvasView: MathBoardCanvasView
    val pdfEngine: NativePdfEngine
    val repository: NotebookRepository
    val writes: NotebookWrites
    var currentDoc: NotebookDoc
    fun loadActivePageIntoCanvas(resetView: Boolean)
    fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean)
}

class CollabSessionController(private val a: CollabWorkspace) {
    var status by mutableStateOf("")
    var code by mutableStateOf("")
    var link by mutableStateOf("")
    var host by mutableStateOf(false)
    var edit by mutableStateOf(false)
    var follow by mutableStateOf(true)
    var followViewport by mutableStateOf(true)
        private set
    var localViewportFollowing by mutableStateOf(true)
        internal set
    fun resumeViewportFollow() { session?.resumeView() }
    var members by mutableStateOf(emptyList<Pair<String,String>>())
    var running by mutableStateOf(false)
    var hosting by mutableStateOf(false)
    private var session:Session?=null
    fun startLocal(ip: String, name: String, key: String) {
        if (a.comparing) { status = "请先退出左右对照"; return }
        if (running || hosting) return
        hosting = true
        status = "正在启动本机服务…"
        CollabHostService.onReady = { port ->
            start("http://127.0.0.1:$port", "", name, key, "http://$ip:$port")
        }
        CollabHostService.onAddressChanged = { address, port ->
            if (address.isBlank()) { session?.updatePublicAddress(""); link = ""; status = "没有可用的局域网地址，请连接 Wi-Fi 或热点" }
            else {
                session?.updatePublicAddress("http://$address:$port")
                if (status.startsWith("没有可用") && code.isNotEmpty()) status = "已连接"
            }
        }
        CollabHostService.onStopped = { error ->
            hosting = false
            stop()
            if (error != null) status = error
        }
        runCatching { CollabHostService.start(a.context, ip) }.onFailure {
            hosting = false; CollabHostService.onReady = null; CollabHostService.onStopped = null; CollabHostService.onAddressChanged = null
            status = "本机服务启动失败：${it.message}"
        }
    }
    fun start(url:String,room:String,name:String,key:String,publicAddress:String=url) {
        if(a.comparing) {status="请先退出左右对照";return}
        if(running) return
        runCatching {
            val s=Session(url.trimEnd('/'),room,name,key,publicAddress.trimEnd('/'))
            session=s;running=true;s.start()
        }.onFailure {stop();status="检查服务地址与密钥"}
    }
    fun stop() {
        session?.close();session=null;running=false;members=emptyList()
        if (hosting) { hosting = false; CollabHostService.onReady = null; CollabHostService.onStopped = null; CollabHostService.onAddressChanged = null; CollabHostService.stop(a.context) }
        link="";code="";host=false;edit=false;follow=true;followViewport=true;localViewportFollowing=true;status=""
    }
    fun policy(write:Boolean,lock:Boolean,view:Boolean=followViewport,kick:String="") =
        session?.client?.policy(write,lock,view,kick)
    fun reconnect() { session?.client?.reconnect() }
    val guest get()=running&&!host
    fun changed(appended:Boolean) { session?.changed(appended) }
    fun page() { session?.page() }
    fun switching(doc:NotebookDoc) { if(running && session?.book!==doc) stop() }

    private inner class Session(url:String,room:String,name:String,key:String,private var publicAddress:String) {
        fun updatePublicAddress(address: String) {
            publicAddress = address
            if (address.isEmpty()) link = ""
            else if (host && code.isNotEmpty()) link = publicAddress + "/join/" + code + if (client.key.isEmpty()) "" else "#room=$code&key=" + client.key
        }
        val scope=CoroutineScope(SupervisorJob()+Dispatchers.Main.immediate)
        val client=LanCollabClient(url,room,key,name,scope,::receive) { message->
            status=message
            if(message.startsWith("已被")||message.startsWith("入房失败")) {stop();status=message}
        }
        var book=if(room.isEmpty()) a.currentDoc else null
        val assets=RoomAssets(a,client)
        val merge=CollabReconciler()
        val queue=Channel<suspend ()->Unit>(256)
        private val board=a.canvasView
        private val ink=RemoteInk(board)
        private val viewport = ViewportRelay(this@CollabSessionController, scope, board, client)
        fun resumeView() = viewport.resume(::selectPage)

        private fun selectPage(id: String) {
            val doc = book ?: return
            val index = doc.pages.indexOfFirst { it.id == id }
            if (index < 0 || index == doc.activePageIndex) return
            doc.activePageIndex = index
            a.writes.request(doc)
            a.loadActivePageIntoCanvas(false)
        }
        private var lastLive=0L
        private var lastId=""
        private var samples=0
        private var metadata=""
        private var active=""
        private var previewJob:Job?=null
        private val viewers=mutableSetOf<String>()
        private val deferred=mutableMapOf<String,Pair<Change,Change>>()
        private var applying=false
        fun start() {
            book?.pages?.forEach(merge::seed)
            scope.launch(Dispatchers.IO) {
                for(task in queue) try {task()} catch(e:Exception) {
                    if(e is CancellationException) throw e
                    withContext(Dispatchers.Main) {status="同步异常 · "+(e.message ?: "检查密钥或附件").take(64)}
                }
            }
            client.connect()
        }
        fun close() {
            viewport.bind(false)
            scope.cancel();queue.cancel();client.stop()
            board.roomSample=null;board.remoteInk=null;board.readOnlyReferenceMode=false;board.invalidate()
        }
        private fun enqueue(block:suspend ()->Unit) {
            if(queue.trySend(block).isFailure) {stop();status="同步积压，已保留本地笔记并退出"}
        }
        private fun live(stroke:InkStroke,laser:Boolean) {
            if(book!==a.currentDoc||(!host&&!edit)||status!="已连接") return
            val now=SystemClock.uptimeMillis()
            if(stroke.id!=lastId) {lastId=stroke.id;samples=0}
            else if(now-lastLive<38) return
            lastLive=now
            val points=stroke.points.drop(if(laser) 0 else samples.coerceAtMost(stroke.points.size)).takeLast(256)
            samples=stroke.points.size
            if(points.isEmpty()) return
            val data=Live(board.referenceTarget().id,stroke.copy(points=points.toMutableList()),laser)
            scope.launch(Dispatchers.Default) {
                runCatching { client.send(if(laser) "presence" else "live_stroke",wire.encodeToString(data)) }
            }
        }
        fun changed(appended:Boolean) {
            if(applying||book!==a.currentDoc||(!host&&!edit)) return
            val changes=if(appended) merge.appended(board.referenceTarget()) else merge.local(board.referenceTarget())
            publish(changes)
            if(host&&changes.any {it.kind!="strokes"}) preview()
        }
        private fun publish(changes:List<Change>,to:String="",web:Boolean=false) {
            if(changes.isEmpty()) return
            enqueue {
                val batch=mutableListOf<JsonObject>()
                var bytes=0
                fun flush() {
                    if(batch.isNotEmpty()) client.send("delta_batch",JsonArray(batch).toString(),to)
                    batch.clear();bytes=0
                }
                for(c in changes) {
                    if(web&&c.kind!="strokes") continue
                    val item=assets.element(c.encode(),true)
                    val size=item.toString().toByteArray().size
                    if(bytes+size>400000) flush()
                    batch+=item;bytes+=size
                }
                flush()
            }
        }
        private fun request(to:String="") {
            val v=merge.vector()
            enqueue {client.send("sync_vector",wire.encodeToString(v),to)}
        }
        fun page(to:String="",force:Boolean=false) {
            val doc=book ?: return
            if (!host) { viewport.align(); return }
            if(applying||doc!==a.currentDoc||code.isEmpty()) return
            val id=doc.currentPage().id
            val mark=doc.title+doc.mode+doc.paperTheme+doc.pages.joinToString { "${it.id}:${it.paperStyle}:${it.artwork}:${it.pdfFileName}" }
            if(!force&&mark==metadata&&id==active) return
            if(force||mark!=metadata) {
                val meta=NotebookDoc(doc.id,doc.title,mode=doc.mode,paperTheme=doc.paperTheme,
                    activePageIndex=doc.activePageIndex,pages=doc.pages.mapTo(mutableListOf()) {
                        NotePage(it.id,it.paperStyle,it.bookmarked,it.pdfFileName,it.pdfPageIndex,artwork=it.artwork)
                    })
                enqueue {
                    val pages=meta.pages.mapTo(mutableListOf()) {assets.page(it,true)}
                    client.send("room_meta",wire.encodeToString(meta.copy(pages=pages)),to)
                }
            }
            if(to.isEmpty()) {
                if(metadata.isNotEmpty()&&metadata!=mark) doc.pages.forEach { publish(merge.local(it)) }
                metadata=mark;active=id
            }
            enqueue {client.send("page_sync",id,to)}
            viewport.broadcast(to)
            preview()
        }
        private fun preview() {
            if(!host||viewers.isEmpty()) return
            previewJob?.cancel()
            previewJob=scope.launch {
                delay(100)
                val doc=book ?: return@launch
                val p=snapshotPage(doc.currentPage()).copy(strokes=mutableListOf())
                val theme=doc.paperTheme
                val a4=doc.mode==CanvasMode.A4_PAGED
                enqueue {
                    val bitmap=Bitmap.createBitmap(1240,1754,Bitmap.Config.ARGB_8888)
                    bitmap.eraseColor(theme.pageColor)
                    MathBoardCanvasView.renderPageToCanvas(Canvas(bitmap),p,theme,a.pdfEngine.background(p,1240,1754),a4)
                    val buf=ByteArrayOutputStream()
                    bitmap.compress(Bitmap.CompressFormat.PNG,100,buf)
                    bitmap.recycle()
                    client.send("preview",JSONObject().put("page",p.id).put("hash",client.upload(buf.toByteArray())).toString())
                }
            }
        }
        private fun receive(f:JSONObject) {
            when(val type=f.getString("type")) {
                "joined" -> {
                    code=client.room
                    link=if(publicAddress.isBlank()) "" else publicAddress+"/join/"+code+if(client.key.isEmpty()) "" else "#room=$code&key="+client.key
                    host=f.getBoolean("host")
                    edit=f.getBoolean("edit");follow=f.getBoolean("follow")
                    followViewport = f.optBoolean("followViewport", follow)
                    viewport.bind(followViewport)
                    status=if(hosting && publicAddress.isBlank()) "没有可用的局域网地址，请连接 Wi-Fi 或热点" else "已连接"
                    board.roomSample=::live;board.remoteInk=com.mathboard.nativeapp.canvas.RemoteInkOverlay(ink::draw)
                    if(host) {
                        page(force=true)
                        for(p in a.currentDoc.pages) publish(merge.local(p))
                    }
                    request()
                }
                "members" -> {
                    val before=members.map { it.first }
                    val list=f.getJSONArray("list")
                    members=(0 until list.length()).map {
                        val m=list.getJSONObject(it)
                        m.getString("id") to (m.getString("name")+" · "+m.getString("role"))
                    }
                    if (hosting && host) CollabHostService.updateRoom(code, members.size)
                    viewers.retainAll(members.map { it.first }.toSet())
                    val unlocked=!edit&&f.getBoolean("edit")
                    val locked=!follow&&f.getBoolean("follow")
                    edit=f.getBoolean("edit");follow=f.getBoolean("follow")
                    val enabled = f.optBoolean("followViewport", follow)
                    if (enabled != followViewport) {
                        followViewport = enabled
                        viewport.bind(enabled)
                        if (enabled && host && !locked) viewport.broadcast()
                    }
                    if(book!=null) board.readOnlyReferenceMode=!host&&!edit
                    if(host&&locked) page(force=true)
                    if(unlocked) request()
                    if((host||edit)&&before.isNotEmpty()) members.filter { it.first !in before }.forEach { request(it.first) }
                }
                "viewport_sync" -> viewport.receive(f)
                "presence","live_stroke" -> {
                    val data=runCatching { wire.decodeFromString<Live>(client.body(f)) }.getOrNull() ?: return
                    if(book!=null && data.stroke.points.size<=256 && data.stroke.width in 0f..500f)
                        ink.append(f.getString("from"),f.getString("name"),data)
                }
                else -> enqueue {
                    val data=client.body(f)
                    val from=f.getString("from")
                    when(type) {
                        "sync_vector" -> {
                            val web=data.startsWith("web:") || data=="web"
                            val v=if(data=="web") emptyMap() else wire.decodeFromString<Map<String,Stamp>>(data.removePrefix("web:"))
                            withContext(Dispatchers.Main) {
                                if(web) viewers.add(from)
                                if(host) page(from,true)
                                if(host||edit) publish(merge.missing(v),from,web)
                            }
                        }
                        "room_meta" -> if(!host&&f.getBoolean("host")) {
                            val doc=wire.decodeFromString<NotebookDoc>(data)
                            require(doc.pages.isNotEmpty()&&doc.pages.distinctBy { it.id }.size==doc.pages.size)
                            val pages=doc.pages.mapTo(mutableListOf()) { assets.page(it,false) }
                            withContext(Dispatchers.Main) { attach(doc.copy(pages=pages)) }
                        }
                        "page_sync" -> if (f.optBoolean("host")) withContext(Dispatchers.Main) {
                            if (!host && follow) selectPage(data)
                            viewport.align()
                        }
                        "delta_batch" -> {
                            val changes=wire.parseToJsonElement(data).jsonArray.map {
                                val change=Change.decode(assets.element(it.jsonObject,false))
                                change to Change.decode(change.encode())
                            }
                            withContext(Dispatchers.Main) { applyChanges(changes) }
                        }
                    }
                }
            }
        }
        private fun attach(incoming:NotebookDoc) {
            val old=book
            val doc=old ?: NotebookDoc(title="协作 · "+incoming.title,pages=mutableListOf())
            val previous=doc.pages.associateBy { it.id }
            val id=doc.pages.getOrNull(doc.activePageIndex)?.id
            doc.pages.clear()
            for(p in incoming.pages) {
                val existing=previous[p.id]
                if(existing!=null) restorePage(p,existing)
                doc.pages.add(p)
            }
            doc.mode=incoming.mode;doc.paperTheme=incoming.paperTheme
            doc.activePageIndex=if(old==null||follow) incoming.activePageIndex.coerceIn(doc.pages.indices)
                else doc.pages.indexOfFirst { it.id==id }.coerceAtLeast(0)
            book=doc
            a.currentDoc=doc
            a.loadActivePageIntoCanvas(old==null)
            board.readOnlyReferenceMode=!edit
            a.writes.request(doc)
            val pending=deferred.values.toList()
            deferred.clear()
            applyChanges(pending)
        }
        private fun applyChanges(changes:List<Pair<Change,Change>>) {
            val doc=book
            val pages=doc?.pages?.associateBy { it.id }.orEmpty()
            val dirty=mutableSetOf<String>()
            applying=true
            try {
                for((c,copy) in changes) {
                    val page=pages[c.page]
                    if(page==null) {
                        if(deferred.size<10000 && (deferred[c.key]?.first?.stamp ?: Stamp(-1))<c.stamp) deferred[c.key]=c to copy
                        continue
                    }
                    if(!merge.merge(c)) continue
                    copy.applyTo(page)
                    dirty.add(c.page)
                    ink.finish(c.value.id)
                }
                if(doc==null||dirty.isEmpty()) return
                val visibleId = doc.currentPage().id
                // Same-size edits can change the display list of a retained, inactive page.
                for (id in dirty) if (id != visibleId) board.invalidateCachedPage(id)
                if (visibleId in dirty) {
                    board.invalidatePeerHistory()
                    board.invalidate()
                    a.onHistoryChanged(false,false)
                    if(host&&changes.any { it.first.kind!="strokes" }) preview()
                }
                for(id in dirty) a.writes.requestPage(doc,pages.getValue(id))
            } finally { applying=false }
        }
    }
}
