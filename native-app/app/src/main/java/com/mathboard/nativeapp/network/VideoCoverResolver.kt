package com.mathboard.nativeapp.network

import android.util.Base64
import com.mathboard.nativeapp.model.VideoCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Native OkHttp Bilibili / YouTube Video Metadata & Cover Resolver with safe host allowlist.
 */
class VideoCoverResolver {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun resolveToCard(rawInput: String, timestampNote: String): VideoCard = withContext(Dispatchers.IO) {
        val normalized = normalizeUrl(rawInput)
        val bvMatch = Regex("BV[0-9A-Za-z]{10}").find(normalized)
        if (bvMatch != null) {
            return@withContext resolveBilibili(bvMatch.value, normalized, timestampNote)
        }
        val ytId = extractYouTubeId(normalized)
        if (ytId != null) {
            return@withContext resolveYouTube(ytId, normalized, timestampNote)
        }
        throw IllegalArgumentException("请输入 B 站（BV 号/链接）或 YouTube 链接")
    }

    private fun resolveBilibili(bvid: String, canonical: String, ts: String): VideoCard {
        val req = Request.Builder()
            .url("https://api.bilibili.com/x/web-interface/view?bvid=$bvid")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; SM-X620)")
            .build()
        var title = "B站视频 ($bvid)"
        var author = ""
        var coverUrl = ""
        httpClient.newCall(req).execute().use { res ->
            if (res.isSuccessful) {
                val data = JSONObject(res.body?.string().orEmpty()).optJSONObject("data")
                if (data != null) {
                    title = data.optString("title", title)
                    author = data.optJSONObject("owner")?.optString("name", "") ?: ""
                    coverUrl = data.optString("pic", "").replaceFirst(Regex("^http://"), "https://")
                }
            }
        }
        val coverB64 = if (coverUrl.isNotBlank() && isAllowedCoverHost(coverUrl)) fetchBase64(coverUrl) else ""
        return VideoCard(
            x = 120f,
            y = 160f,
            title = title,
            author = author,
            sourceUrl = "https://www.bilibili.com/video/$bvid",
            timestampNote = ts.ifBlank { "00:00" },
            coverBase64 = coverB64
        )
    }

    private fun resolveYouTube(videoId: String, canonical: String, ts: String): VideoCard {
        var title = "YouTube ($videoId)"
        var author = ""
        runCatching {
            val req = Request.Builder()
                .url("https://www.youtube.com/oembed?url=https://www.youtube.com/watch?v=$videoId&format=json")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (res.isSuccessful) {
                    val obj = JSONObject(res.body?.string().orEmpty())
                    title = obj.optString("title", title)
                    author = obj.optString("author_name", "")
                }
            }
        }
        val coverUrl = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"
        val coverB64 = fetchBase64(coverUrl)
        return VideoCard(
            x = 120f,
            y = 160f,
            title = title,
            author = author,
            sourceUrl = canonical,
            timestampNote = ts.ifBlank { "00:00" },
            coverBase64 = coverB64
        )
    }

    private fun fetchBase64(url: String): String {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://www.bilibili.com/")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) "" else Base64.encodeToString(res.body?.bytes() ?: ByteArray(0), Base64.NO_WRAP)
            }
        }.getOrDefault("")
    }

    companion object {
        private val ALLOWED_SUFFIXES = listOf("hdslb.com", "bilivideo.com", "ytimg.com", "ggpht.com", "googleusercontent.com")

        fun normalizeUrl(raw: String): String {
            val t = raw.trim()
            if (t.matches(Regex("^BV[0-9A-Za-z]{10}$"))) return "https://www.bilibili.com/video/$t"
            return if (t.startsWith("http://") || t.startsWith("https://")) t.replaceFirst(Regex("^http://"), "https://")
            else "https://$t"
        }

        fun extractYouTubeId(url: String): String? {
            val pats = listOf(
                Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
                Regex("[?&]v=([A-Za-z0-9_-]{11})"),
                Regex("youtube\\.com/embed/([A-Za-z0-9_-]{11})")
            )
            for (p in pats) p.find(url)?.let { return it.groupValues[1] }
            return null
        }

        fun isAllowedCoverHost(url: String): Boolean {
            val u = url.toHttpUrlOrNull() ?: return false
            if (u.scheme != "https") return false
            val h = u.host.lowercase()
            return ALLOWED_SUFFIXES.any { h == it || h.endsWith(".$it") }
        }
    }
}
