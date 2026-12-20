package com.mathboard.nativeapp.network

import android.content.Context
import java.io.File
import java.net.InetAddress
import java.security.MessageDigest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

class FormulaMirrorSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("local_formula_ocr", Context.MODE_PRIVATE)
    private val key = "custom_mirror_base_url"

    fun getCustomMirrorUrl() = prefs.getString(key, "").orEmpty()

    fun setCustomMirrorUrl(raw: String): Result<String> =
        ModelMirrors.normalizeCustomMirrorUrl(raw).mapCatching {
            val value = raw.trim()
            if (value.isEmpty()) resetCustomMirrorUrl() else prefs.edit().putString(key, value).apply()
            value
        }

    fun resetCustomMirrorUrl() = prefs.edit().remove(key).apply()
}

data class Artifact(val name: String, val uri: String, val length: Long, val sha: String)

data class MirrorCandidate(val url: HttpUrl, val isCustom: Boolean)

object ModelMirrors {
    private const val LEGACY_PATH = "breezedeus/pix2text-mfr/resolve/main/"
    // Original 1.0 files, measured from main. Never substitute these for the 1.5 KV model.
    val legacyAssets = listOf(
        Artifact("tokenizer.json", LEGACY_PATH + "tokenizer.json", 39161L,
            "3e2ab757277d22639bec28c9d7972e352d3d1dba223051fa674002dc5ab64df3"),
        Artifact("decoder_model.onnx", LEGACY_PATH + "decoder_model.onnx", 30114937L,
            "fd0f92d7a012f3dae41e1ac79421aea0ea888b5a66cb3f9a004e424f82f3daed"),
        Artifact("encoder_model.onnx", LEGACY_PATH + "encoder_model.onnx", 87496990L,
            "bd8d5c322792e9ec45793af5569e9748f82a3d728a9e00213dbfc56c1486f37d"),
    )

    fun safeAddress(ip: InetAddress) =
        !ip.isLoopbackAddress && !ip.isLinkLocalAddress && !ip.isAnyLocalAddress && !ip.isMulticastAddress

    fun checkTarget(url: HttpUrl, custom: Boolean) {
        require(url.isHttps) { "仅支持 https:// 开头的镜像地址" }
        require(url.username.isEmpty() && url.password.isEmpty()) { "镜像地址不能包含账号或密码" }
        val host = url.host.trimEnd('.')
        require(host.isNotEmpty() && host != "localhost" && !host.endsWith(".localhost")) { "不支持本机地址" }
        if (':' in host || host.all { it.isDigit() || it == '.' }) {
            require((':' in host || (host.count { it == '.' } == 3 && host.split('.').all { it.toIntOrNull() in 0..255 })) &&
                safeAddress(InetAddress.getByName(host))) { "不支持回环或链路本地地址" }
        }
        require(custom || (url.port == 443 && isAllowedHost(url.host))) { "内置镜像跳转到非授权域名" }
    }

    fun normalizeCustomMirrorUrl(raw: String, path: String = LEGACY_PATH): Result<String> = runCatching {
        val value = raw.trim()
        if (value.isEmpty()) return@runCatching ""
        require(value.startsWith("https://", true)) { "仅支持 https:// 开头的镜像地址" }
        val url = requireNotNull(value.toHttpUrlOrNull()) { "镜像地址格式不正确" }
        checkTarget(url, true)
        require(url.query == null && url.fragment == null) { "请填写不含查询参数或片段的镜像目录" }
        if (url.encodedPath == "/") url.toString() + path else url.toString().trimEnd('/') + "/"
    }

    fun candidates(raw: String, asset: Artifact): List<MirrorCandidate> = buildList {
        val path = asset.uri.substringBeforeLast('/') + "/"
        val base = normalizeCustomMirrorUrl(raw, path).getOrNull()
        if (!base.isNullOrBlank()) add(MirrorCandidate(requireNotNull((base + asset.uri.substringAfterLast('/')).toHttpUrlOrNull()), true))
        for (host in listOf("hf-mirror.com", "huggingface.co")) {
            add(MirrorCandidate(requireNotNull("https://$host/${asset.uri}".toHttpUrlOrNull()), false))
        }
    }

    // A null result from the transport means pause. Keep the partial file for Range.
    suspend fun fetchVerified(
        raw: String, asset: Artifact, tmp: File,
        fetch: suspend (MirrorCandidate) -> MessageDigest?,
    ): Boolean {
        if (tmp.length() >= asset.length && retainVerified(tmp, asset)) return true
        val errors = mutableListOf<String>()
        for (source in candidates(raw, asset)) {
            try {
                val digest = fetch(source) ?: return false
                check(tmp.length() == asset.length) { "下载中断，可续传" }
                check(retainVerified(tmp, asset, digest)) { "校验失败：${asset.name} SHA-256 不匹配" }
                return true
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                val reason = when (e) {
                    is java.net.UnknownHostException -> "无法解析或受限地址"
                    is java.net.SocketTimeoutException -> "连接超时"
                    is IllegalArgumentException, is IllegalStateException -> e.message?.take(96)
                    else -> e.javaClass.simpleName
                }
                errors += source.url.host + " · " + reason
            }
        }
        error(errors.joinToString("；"))
    }

    fun digestOf(file: File): MessageDigest {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md
    }

    fun valid(file: File, asset: Artifact, digest: MessageDigest? = null): Boolean =
        file.isFile && file.length() == asset.length &&
            (digest ?: digestOf(file)).digest().joinToString("") { "%02x".format(it) }.equals(asset.sha, true)

    fun retainVerified(file: File, asset: Artifact, digest: MessageDigest? = null): Boolean {
        if (valid(file, asset, digest)) return true
        if (file.exists()) check(file.delete()) { "无法清理损坏的模型文件" }
        return false
    }

    private val ALLOWED_HOSTS = listOf("hf-mirror.com", "huggingface.co", "hf.co", "modelscope.cn", "aliyuncs.com")

    fun isAllowedHost(host: String): Boolean {
        val h = host.lowercase()
        return ALLOWED_HOSTS.any { h == it || h.endsWith(".$it") }
    }

    fun checkRange(header: String?, offset: Long, length: Long) {
        require(offset in 0 until length && header == "bytes $offset-${length - 1}/$length") {
            "续传区间与模型大小不符"
        }
    }
}
