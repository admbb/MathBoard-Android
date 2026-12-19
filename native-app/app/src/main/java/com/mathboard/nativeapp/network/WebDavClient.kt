package com.mathboard.nativeapp.network

import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import java.io.File
import java.util.concurrent.TimeUnit
import javax.xml.parsers.DocumentBuilderFactory

internal class WebDavClient(address:String,user:String,password:String,base:OkHttpClient=SharedHttpClient.base) {
    private val root = (address.trim().trimEnd('/')+"/").toHttpUrl().also {
        require(it.isHttps && it.username.isEmpty() && it.password.isEmpty() && it.query==null && it.fragment==null) {
            "请输入 HTTPS WebDAV 目录，账号和密码请分开填写"
        }
    }
    private val auth = Credentials.basic(user,password,Charsets.UTF_8)
    private val client = base.newBuilder().followRedirects(false)
        .readTimeout(60,TimeUnit.SECONDS).writeTimeout(90,TimeUnit.SECONDS).build()

    private fun request(path:String,method:String,body:RequestBody?=null,headers:Map<String,String> = emptyMap()):Response {
        require(path.split('/').none { it==".." || it=="." } && !path.startsWith('/'))
        val url = if(path.isEmpty()) root else root.newBuilder().addPathSegments(path).build()
        val builder = Request.Builder().url(url).header("Authorization",auth).method(method,body)
        headers.forEach { (k,v)-> builder.header(k,v) }
        return client.newCall(builder.build()).execute()
    }
    private fun Response.checkStatus(vararg other:Int) {
        check(isSuccessful || code in other) { if(code==412) "远端有新改动，请重新备份" else "WebDAV HTTP $code" }
    }
    fun list(path:String):List<String> {
        val xml = """<propfind xmlns="DAV:"><prop><resourcetype/></prop></propfind>"""
        return request(path,"PROPFIND",xml.toRequestBody("application/xml".toMediaType()),mapOf("Depth" to "1")).use { r ->
            r.checkStatus()
            val bytes = r.peekBody(2097153).bytes()
            require(bytes.size<=2097152 && !bytes.decodeToString().contains("<!DOCTYPE",true))
            val factory = DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                isExpandEntityReferences = false
            }
            val nodes = factory.newDocumentBuilder().apply {
                setEntityResolver { _,_-> throw java.io.IOException("不支持外部 XML 引用") }
            }.parse(bytes.inputStream()).getElementsByTagNameNS("DAV:","href")
            List(nodes.length){ nodes.item(it).textContent.substringAfterLast('/') }
        }
    }
    fun mkdir(path:String) = request("$path/","MKCOL","".toRequestBody()).use { it.checkStatus(405) }
    fun exists(path:String) = request(path,"HEAD").use { it.checkStatus(404);it.isSuccessful }
    fun put(path:String,body:RequestBody,condition:Map<String,String> = emptyMap()) =
        request(path,"PUT",body,condition).use { it.checkStatus() }
    fun remove(path:String) = request(path,"DELETE").use { it.checkStatus(404) }
    fun fetch(path:String):Pair<ByteArray,String?>? = request(path,"GET").use {
        it.checkStatus(404)
        if(it.code==404) null else {
            val bytes = it.peekBody(8388609).bytes()
            require(bytes.size<=8388608)
            bytes to it.header("ETag")
        }
    }
    fun download(path:String,file:File) = request(path,"GET").use { r ->
        r.checkStatus()
        file.outputStream().use { out ->
            val source = requireNotNull(r.body).source()
            val buffer = ByteArray(65536)
            var total = 0L
            while(true) {
                val n = source.read(buffer)
                if(n<0) break
                total += n
                require(total<=512L*1024*1024)
                out.write(buffer,0,n)
            }
            out.fd.sync()
        }
    }
}
