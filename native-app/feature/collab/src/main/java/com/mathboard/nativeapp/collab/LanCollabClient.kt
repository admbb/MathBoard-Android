package com.mathboard.nativeapp.collab

import java.net.*
import java.security.*
import java.util.Base64
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.spec.*
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

internal fun sha(bytes:ByteArray)=MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
internal fun newKey()=Base64.getUrlEncoder().withoutPadding().encodeToString(ByteArray(16).also { SecureRandom().nextBytes(it) })

internal class RoomCipher(key:String) {
    private val secret=key.takeIf(String::isNotBlank)?.let {
        SecretKeySpec(Base64.getUrlDecoder().decode(it).also { bytes->require(bytes.size==16) },"AES")
    }
    fun transform(data:ByteArray,encrypt:Boolean,aad:String):ByteArray {
        val k=secret ?: return data
        val c=Cipher.getInstance("AES/GCM/NoPadding")
        if(encrypt) c.init(Cipher.ENCRYPT_MODE,k)
        else c.init(Cipher.DECRYPT_MODE,k,GCMParameterSpec(128,data,0,12))
        c.updateAAD(aad.toByteArray())
        return if(encrypt) c.iv+c.doFinal(data) else c.doFinal(data,12,data.size-12)
    }
}

internal class LanCollabClient(
    val address:String, var room:String, val key:String, private val name:String,
    private val scope:CoroutineScope, private val receive:(JSONObject)->Unit,
    private val status:(String)->Unit
) {
    private val endpoint=address.toHttpUrl()
    private val crypto=RoomCipher(key)
    private val id=java.util.UUID.randomUUID().toString()
    private var resume=""
    private var secret=""
    @Volatile private var ticket=""
    @Volatile private var socket:WebSocket?=null
    @Volatile private var stopped=false
    private val callLock = Any()
    private val activeCalls = mutableSetOf<Call>()
    private var retries=0
    private val http=com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder().pingInterval(20,TimeUnit.SECONDS)
        .connectionPool(okhttp3.ConnectionPool()).proxy(Proxy.NO_PROXY).followRedirects(false).dns(object:Dns {
            override fun lookup(hostname:String):List<InetAddress> {
                val addresses=InetAddress.getAllByName(endpoint.host).toList()
                if(addresses.any { !it.isSiteLocalAddress&&!it.isLoopbackAddress&&!it.isLinkLocalAddress })
                    throw UnknownHostException("仅限局域网")
                return addresses
            }
        }).build()
    // A dedicated local-only hostname uses the existing .local policy. DNS is pinned to the selected LAN endpoint.
    private val base=endpoint.newBuilder().host("mathboard.local").build().toString().trimEnd('/')
    init {
        require(endpoint.scheme=="http"&&endpoint.username.isEmpty()&&endpoint.password.isEmpty()&&
            endpoint.encodedPath=="/"&&endpoint.query==null&&endpoint.fragment==null)
    }
    fun connect() {
        status("连接中…")
        socket=http.newWebSocket(Request.Builder().url(base).build(),object:WebSocketListener(){
            override fun onOpen(ws:WebSocket,response:Response) {
                ws.send(JSONObject().put("type","join").put("room",room).put("create",room.isEmpty())
                    .put("name",name).put("id",id).put("secret",secret).put("resume",resume)
                    .put("encrypted",key.isNotEmpty()).toString())
            }
            override fun onMessage(ws:WebSocket,text:String) {
                val f=runCatching { JSONObject(text) }.getOrNull() ?: return
                scope.launch(Dispatchers.Main.immediate) {
                    if(socket!==ws) return@launch
                    if(f.optString("type")=="joined") {
                        retries=0
                        room=f.getString("room");ticket=f.getString("ticket")
                        secret=f.optString("secret","");resume=f.getString("resume")
                    }
                    receive(f)
                }
            }
            override fun onClosing(ws:WebSocket,code:Int,reason:String) { ws.close(1000,null) }
            override fun onClosed(ws:WebSocket,code:Int,reason:String)=lost(ws,code)
            override fun onFailure(ws:WebSocket,t:Throwable,response:Response?)=lost(ws,0)
        })
    }
    private fun lost(ws:WebSocket,code:Int) {
        scope.launch(Dispatchers.Main) {
            if(ws!==socket) return@launch
            socket=null
            if(code in 4000..4099) { status(if(code==4004) "已被移出房间" else "入房失败，请检查房间码和密钥");return@launch }
            status("网络断开，正在重连")
            delay(1000L shl (retries++).coerceAtMost(5))
            connect()
        }
    }
    fun reconnect() { socket?.cancel() }
    fun stop() {
        val calls = synchronized(callLock) { stopped=true; activeCalls.toList() }
        socket?.cancel();socket=null
        calls.forEach { it.cancel() }
        http.connectionPool.evictAll()
    }
    fun policy(edit:Boolean,follow:Boolean,followViewport:Boolean=follow,kick:String="") {
        socket?.send(JSONObject().put("type","policy").put("edit",edit).put("follow",follow).put("followViewport",followViewport).put("kick",kick).toString())
    }
    fun send(type:String,data:String,to:String="") {
        val body=if(key.isEmpty()) data else Base64.getEncoder().encodeToString(
            crypto.transform(data.toByteArray(),true,"$room:$type"))
        val msg=JSONObject().put("type",type).put("body",body).put("to",to).toString()
        require(msg.toByteArray().size<2097152) { "单个元素过大" }
        if((type=="presence"||type=="live_stroke"||type=="viewport_sync") && (socket?.queueSize() ?: 0)>131072) return
        socket?.send(msg)
    }
    fun body(f:JSONObject):String {
        val raw=f.getString("body")
        return if(key.isEmpty()) raw else crypto.transform(Base64.getDecoder().decode(raw),false,
            "$room:${f.getString("type")}").decodeToString()
    }
    private val uploaded=mutableMapOf<String,String>()
    private fun <T> execute(request: Request, block: (Response) -> T): T {
        val call = synchronized(callLock) {
            check(!stopped) { "协作会话已关闭" }
            http.newCall(request).also { activeCalls.add(it) }
        }
        return try { call.execute().use(block) } finally { synchronized(callLock) { activeCalls.remove(call) } }
    }
    private fun request(hash:String):Request.Builder {
        check(!stopped) { "协作会话已关闭" }
        require(hash.matches(Regex("[a-f0-9]{64}")))
        return Request.Builder().url("$base/rooms/$room/blobs/$hash").header("Authorization","Bearer $ticket")
            .tag(LanCollabClient::class.java, this)
    }
    fun upload(bytes:ByteArray):String {
        require(bytes.size in 1..(40*1024*1024-28)) { "附件超过 40 MB" }
        val digest=sha(bytes)
        return uploaded.getOrPut(digest) {
            val data=crypto.transform(bytes,true,"$room:blob")
            val hash=sha(data)
            if(!execute(request(hash).head().build()) { it.isSuccessful }) {
                execute(request(hash).put(data.toRequestBody()).build()) {
                    check(it.isSuccessful) { "附件上传失败 ${it.code}" }
                }
            }
            hash
        }
    }
    fun download(hash:String):ByteArray = execute(request(hash).build()) { res ->
        val b=requireNotNull(res.body)
        require(res.isSuccessful&&b.contentLength() in 1..41943040) { "附件缺失或长度无效" }
        val bytes=b.bytes()
        check(sha(bytes)==hash)
        crypto.transform(bytes,false,"$room:blob")
    }
}
