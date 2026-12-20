package com.mathboard.nativeapp.network

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

internal object DouyinShare {
    private val links=Regex("""https?://[a-zA-Z0-9./_?=&%+#~-]+""",RegexOption.IGNORE_CASE)
    private val path=Regex("""^/(?:share/)?video/(\d{10,22})/?$""")
    private val short=Regex("""^/[a-zA-Z0-9_-]{4,64}/?$""")
    private fun allowed(u:HttpUrl)=u.isHttps && u.port==443 && u.username.isEmpty() &&
        u.password.isEmpty() && u.host in setOf("v.douyin.com","www.douyin.com","douyin.com",
            "m.douyin.com","www.iesdouyin.com","iesdouyin.com")
    private val digits = Regex("[0-9]{10,22}")
    fun videoId(raw: String): String? = raw.toHttpUrlOrNull()?.let { videoId(it) }

    private fun videoId(u: HttpUrl): String? {
        if (!allowed(u)) return null
        return path.matchEntire(u.encodedPath)?.groupValues?.get(1)
            ?: u.queryParameter("modal_id")?.takeIf(digits::matches)
    }

    fun canonical(u: HttpUrl): String? =
        videoId(u)?.let { "https://www.douyin.com/video/$it" }

    fun extract(raw:String):String? {
        for(match in links.findAll(raw)) {
            val u=match.value.trimEnd('.').replaceFirst(Regex("^http:",RegexOption.IGNORE_CASE),"https:").toHttpUrlOrNull() ?: continue
            if(!allowed(u)) continue
            canonical(u)?.let {return it}
            if(u.host=="v.douyin.com"&&short.matches(u.encodedPath)) return "https://v.douyin.com"+u.encodedPath
        }
        return null
    }
    fun resolve(url:String,http:OkHttpClient):String {
        var u=url.toHttpUrlOrNull() ?: return url
        if (!allowed(u)) return url
        canonical(u)?.let {return it}
        val client=http.newBuilder().followRedirects(false).callTimeout(2,TimeUnit.SECONDS).build()
        repeat(3) {
            val next=try {
                client.newCall(Request.Builder().url(u).header("User-Agent","Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Mobile Safari/537.36").build())
                    .execute().use { r->r.header("Location")?.let { u.resolve(it) } }
            } catch(_:java.io.IOException) {null} ?: return url
            if(!allowed(next)) return url
            canonical(next)?.let {return it}
            u=next
        }
        return url
    }
    fun title(raw:String)=Regex("【([^】]+)】").find(raw)?.groupValues?.get(1)?.take(64) ?: "抖音视频"
}
