package com.mathboard.nativeapp.network

import android.util.Base64
import com.mathboard.nativeapp.model.VideoCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Native OkHttp Video Metadata, Cover & Embed Playback Resolver.
 * Supports:
 * - Bilibili full URLs, scheme-less URLs, bare BV IDs, and b23.tv short links (with p= & t= preservation)
 * - YouTube watch / youtu.be / shorts / embed links (with t= preservation)
 * - Direct video URLs (.mp4 / .webm / .m3u8) and generic HTTPS educational links
 */
class VideoCoverResolver {

    data class EmbedPlaybackSpec(
        val platformLabel: String,
        val embedUrl: String,
        val isDirectVideo: Boolean = false,
        val referer: String? = null,
        val webFallbackUrl: String? = null,
        val useIframeWrapper: Boolean = false
    )

    private val httpClient = com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(false)
        .build()

    private val titleClient by lazy {
        httpClient.newBuilder().followRedirects(false).callTimeout(2, TimeUnit.SECONDS).build()
    }

    private fun douyinTitle(link: String): String? {
        val id = DouyinShare.videoId(link) ?: return null
        val request = Request.Builder()
            .url("https://open.douyin.com/api/douyin/v1/video/get_iframe_by_video?video_id=$id")
            .build()
        return try {
            titleClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val json = JSONObject(response.peekBody(65536L).string())
                if (json.optInt("err_no", -1) != 0) return null
                (json.optJSONObject("data")?.opt("video_title") as? String)
                    ?.trim()?.takeIf { it.isNotEmpty() }?.take(160)
            }
        } catch (_: java.io.IOException) { null }
          catch (_: org.json.JSONException) { null }
    }

    suspend fun resolveToCard(rawInput: String, timestampNote: String): VideoCard = withContext(Dispatchers.IO) {
        DouyinShare.extract(rawInput)?.let { link ->
            val resolved = DouyinShare.resolve(link, httpClient)
            return@withContext VideoCard(x=120f,y=160f,title=douyinTitle(resolved) ?: DouyinShare.title(rawInput),author="抖音",
                sourceUrl=resolved,timestampNote=timestampNote.ifBlank { "00:00" })
        }
        val normalized = normalizeUrl(rawInput)
        val parsed = normalized.toHttpUrlOrNull()
            ?: throw IllegalArgumentException("请输入有效的视频链接或 B 站 BV 号")
        if (parsed.scheme != "https" || isBlockedHost(parsed.host)) {
            throw IllegalArgumentException("仅支持安全的公网 HTTPS 视频链接")
        }

        // Expand b23.tv short links safely
        val expanded = if (parsed.host.equals("b23.tv", ignoreCase = true) || parsed.host.endsWith(".b23.tv", ignoreCase = true)) {
            expandShortLink(normalized)
        } else {
            normalized
        }

        val bvMatch = Regex("BV[0-9A-Za-z]{10}").find(expanded)
        if (bvMatch != null) {
            return@withContext resolveBilibili(bvMatch.value, expanded, timestampNote)
        }
        val ytId = extractYouTubeId(expanded)
        if (ytId != null) {
            return@withContext resolveYouTube(ytId, expanded, timestampNote)
        }
        if (isDirectVideoUrl(expanded)) {
            val fileName = expanded.toHttpUrlOrNull()?.pathSegments?.lastOrNull()?.takeIf { it.isNotBlank() } ?: "直链视频"
            return@withContext VideoCard(
                x = 120f,
                y = 160f,
                title = fileName,
                author = "直链视频",
                sourceUrl = expanded,
                timestampNote = timestampNote.ifBlank { "00:00" },
                coverBase64 = ""
            )
        }

        // Generic educational webpage video fallback
        val hostTitle = expanded.toHttpUrlOrNull()?.host ?: "教学视频"
        val pageTitle = fetchHtmlTitle(expanded) ?: hostTitle
        return@withContext VideoCard(
            x = 120f,
            y = 160f,
            title = pageTitle,
            author = hostTitle,
            sourceUrl = expanded,
            timestampNote = timestampNote.ifBlank { "00:00" },
            coverBase64 = ""
        )
    }

    private fun expandShortLink(url: String): String {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; SM-X620)")
                .build()
            httpClient.newCall(req).execute().use { res ->
                val finalUrl = res.request.url.toString()
                val u = finalUrl.toHttpUrlOrNull()
                if (u != null && u.scheme == "https" && !isBlockedHost(u.host)) finalUrl else url
            }
        }.getOrDefault(url)
    }

    private fun resolveBilibili(bvid: String, canonical: String, ts: String): VideoCard {
        val urlObj = canonical.toHttpUrlOrNull()
        val pageNum = urlObj?.queryParameter("p")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
        val querySeconds = parseTimestampSeconds(urlObj?.queryParameter("t"))
        val effectiveTs = when {
            ts.isNotBlank() && ts != "00:00" -> ts
            querySeconds > 0 -> formatSeconds(querySeconds)
            else -> "00:00"
        }

        val req = Request.Builder()
            .url("https://api.bilibili.com/x/web-interface/view?bvid=$bvid")
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; SM-X620)")
            .header("Referer", "https://www.bilibili.com/")
            .build()
        var title = "B站视频 ($bvid)"
        var author = ""
        var coverUrl = ""
        runCatching {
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
        }
        val coverB64 = if (coverUrl.isNotBlank() && isAllowedCoverHost(coverUrl)) fetchBase64(coverUrl) else ""
        val cleanSource = buildString {
            append("https://www.bilibili.com/video/").append(bvid)
            val params = mutableListOf<String>()
            if (pageNum > 1) params.add("p=$pageNum")
            if (querySeconds > 0) params.add("t=$querySeconds")
            if (params.isNotEmpty()) append("?").append(params.joinToString("&"))
        }
        return VideoCard(
            x = 120f,
            y = 160f,
            title = title,
            author = author,
            sourceUrl = cleanSource,
            timestampNote = effectiveTs,
            coverBase64 = coverB64
        )
    }

    private fun resolveYouTube(videoId: String, canonical: String, ts: String): VideoCard {
        val urlObj = canonical.toHttpUrlOrNull()
        val querySeconds = parseTimestampSeconds(urlObj?.queryParameter("t") ?: urlObj?.queryParameter("start"))
        val effectiveTs = when {
            ts.isNotBlank() && ts != "00:00" -> ts
            querySeconds > 0 -> formatSeconds(querySeconds)
            else -> "00:00"
        }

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
        val cleanSource = if (querySeconds > 0) {
            "https://www.youtube.com/watch?v=$videoId&t=$querySeconds"
        } else {
            "https://www.youtube.com/watch?v=$videoId"
        }
        return VideoCard(
            x = 120f,
            y = 160f,
            title = title,
            author = author,
            sourceUrl = cleanSource,
            timestampNote = effectiveTs,
            coverBase64 = coverB64
        )
    }

    private fun fetchHtmlTitle(url: String): String? {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; SM-X620)")
                .build()
            httpClient.newCall(req).execute().use { res ->
                if (!res.isSuccessful) return@use null
                val body = res.body?.string()?.take(32768).orEmpty()
                val m = Regex("<title[^>]*>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE).find(body)
                m?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()?.take(80)
            }
        }.getOrNull()
    }

    private fun fetchBase64(url: String): String {
        return runCatching {
            val req = Request.Builder()
                .url(url)
                .header("Referer", "https://www.bilibili.com/")
                .header("User-Agent", "Mozilla/5.0 (Linux; Android 15; SM-X620)")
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
            if (t.startsWith("//")) return "https:$t"
            return if (t.startsWith("http://") || t.startsWith("https://")) {
                t.replaceFirst(Regex("^http://"), "https://")
            } else {
                "https://$t"
            }
        }

        fun extractYouTubeId(url: String): String? {
            val pats = listOf(
                Regex("youtu\\.be/([A-Za-z0-9_-]{11})"),
                Regex("[?&]v=([A-Za-z0-9_-]{11})"),
                Regex("youtube\\.com/embed/([A-Za-z0-9_-]{11})"),
                Regex("youtube\\.com/shorts/([A-Za-z0-9_-]{11})")
            )
            for (p in pats) p.find(url)?.let { return it.groupValues[1] }
            return null
        }

        fun isDirectVideoUrl(url: String): Boolean {
            val path = url.toHttpUrlOrNull()?.encodedPath?.lowercase() ?: return false
            return path.endsWith(".mp4") || path.endsWith(".webm") || path.endsWith(".m3u8") || path.endsWith(".mov")
        }

        fun looksLikeVideoInput(raw: String): Boolean {
            val t = raw.trim()
            if (DouyinShare.extract(t)!=null) return true
            if (t.isBlank() || t.contains('\n')) return false
            if (t.matches(Regex("^BV[0-9A-Za-z]{10}$"))) return true
            val low = t.lowercase()
            return low.contains("bilibili.com/") || low.contains("b23.tv/") ||
                low.contains("youtube.com/") || low.contains("youtu.be/") ||
                low.endsWith(".mp4") || low.endsWith(".webm")
        }

        fun buildEmbedSpec(sourceUrl: String, timestampNote: String = "00:00"): EmbedPlaybackSpec {
            if (sourceUrl.startsWith("content://") || sourceUrl.startsWith("file://")) {
                return EmbedPlaybackSpec("本地视频", sourceUrl, isDirectVideo = true)
            }
            DouyinShare.extract(sourceUrl)?.let { link ->
                val vid = DouyinShare.videoId(link) ?: return EmbedPlaybackSpec("抖音", link)
                return EmbedPlaybackSpec(
                    platformLabel = "抖音",
                    embedUrl = "https://open.douyin.com/player/video?vid=$vid&autoplay=0",
                    referer = "https://open.douyin.com/",
                    webFallbackUrl = link,
                    useIframeWrapper = true
                )
            }
            val normalized = normalizeUrl(sourceUrl)
            val urlObj = normalized.toHttpUrlOrNull()
            val startSec = parseTimestampSeconds(timestampNote).takeIf { it > 0 }
                ?: parseTimestampSeconds(urlObj?.queryParameter("t"))

            val bvMatch = Regex("BV[0-9A-Za-z]{10}").find(normalized)
            if (bvMatch != null) {
                val bvid = bvMatch.value
                val page = urlObj?.queryParameter("p")?.toIntOrNull()?.coerceAtLeast(1) ?: 1
                val embed = buildString {
                    append("https://player.bilibili.com/player.html?isOutside=true&bvid=").append(bvid)
                    append("&page=").append(page)
                    append("&high_quality=1&danmaku=0&autoplay=0")
                    if (startSec > 0) append("&t=").append(startSec)
                }
                val webUrl = "https://www.bilibili.com/video/$bvid?p=$page" + if (startSec > 0) "&t=$startSec" else ""
                return EmbedPlaybackSpec(
                    platformLabel = "B站播放器",
                    embedUrl = embed,
                    isDirectVideo = false,
                    referer = "https://www.bilibili.com/",
                    webFallbackUrl = webUrl,
                    useIframeWrapper = true
                )
            }

            val ytId = extractYouTubeId(normalized)
            if (ytId != null) {
                val embed = buildString {
                    append("https://www.youtube.com/embed/").append(ytId)
                    append("?autoplay=1&playsinline=1&rel=0")
                    if (startSec > 0) append("&start=").append(startSec)
                }
                return EmbedPlaybackSpec(
                    platformLabel = "YouTube",
                    embedUrl = embed,
                    isDirectVideo = false,
                    referer = "https://www.youtube.com/",
                    webFallbackUrl = "https://www.youtube.com/watch?v=$ytId",
                    useIframeWrapper = false
                )
            }

            if (isDirectVideoUrl(normalized)) {
                return EmbedPlaybackSpec("直链视频", normalized, isDirectVideo = true)
            }

            return EmbedPlaybackSpec("网页视频", normalized, isDirectVideo = false)
        }

        fun parseTimestampSeconds(raw: String?): Int {
            val t = raw?.trim().orEmpty()
            if (t.isEmpty()) return 0
            t.toIntOrNull()?.let { return it.coerceAtLeast(0) }
            val parts = t.split(":").mapNotNull { it.trim().toIntOrNull() }
            return when (parts.size) {
                2 -> (parts[0] * 60 + parts[1]).coerceAtLeast(0)
                3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]).coerceAtLeast(0)
                else -> 0
            }
        }

        fun formatSeconds(sec: Int): String {
            val s = sec.coerceAtLeast(0)
            val h = s / 3600
            val m = (s % 3600) / 60
            val r = s % 60
            return if (h > 0) String.format("%02d:%02d:%02d", h, m, r) else String.format("%02d:%02d", m, r)
        }

        fun isAllowedCoverHost(url: String): Boolean {
            val u = url.toHttpUrlOrNull() ?: return false
            if (u.scheme != "https") return false
            val h = u.host.lowercase()
            return ALLOWED_SUFFIXES.any { h == it || h.endsWith(".$it") }
        }

        fun isBlockedHost(host: String): Boolean {
            val h = host.lowercase().trim('[', ']')
            if (h.isEmpty() || h == "localhost" || h.endsWith(".localhost") || h.endsWith(".local")) return true
            val addr = runCatching { InetAddress.getByName(h) }.getOrNull() ?: return false
            return addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress
        }
    }
}
