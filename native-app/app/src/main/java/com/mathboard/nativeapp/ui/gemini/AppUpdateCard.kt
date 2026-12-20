package com.mathboard.nativeapp.ui.gemini

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Call
import org.json.JSONObject
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import com.mathboard.nativeapp.BuildConfig
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

@Serializable
internal data class AppRelease(val code: Long, val name: String, val url: String, val digest: String, val size: Long, val notes: String = "")
internal fun isReleaseCacheFresh(now: Long, checked: Long): Boolean = now - checked in 0 until 6 * 60 * 60 * 1000L
internal data class ReleaseFetch(val payload: AppRelease, val etag: String?)

internal object AppUpdates {
    private val client = com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder().callTimeout(5, TimeUnit.MINUTES).build()
    fun parse(json: String, debug: Boolean = false): AppRelease? {
        if (!debug) return parseAsset(JSONObject(json), false)
        val releases = org.json.JSONArray(json)
        return (0 until releases.length()).mapNotNull { index ->
            val root = releases.optJSONObject(index) ?: return@mapNotNull null
            if (root.optBoolean("draft")) null else parseAsset(root, true)
        }.maxByOrNull { it.code }
    }

    private fun parseAsset(root: JSONObject, debug: Boolean): AppRelease? {
        val suffix = if (debug) "-debug" else ""
        val assets = root.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val code = Regex("^MathBoard-([0-9]+)-arm64${suffix}\\.apk$").matchEntire(asset.optString("name"))?.groupValues?.get(1)?.toLongOrNull() ?: continue
            val digest = asset.optString("digest").removePrefix("sha256:")
            val url = asset.optString("browser_download_url")
            val size = asset.optLong("size")
            if (digest.matches(Regex("[0-9a-f]{64}")) && url.startsWith("https://github.com/admbb/MathBoard-Android/releases/download/") && size in 1..250_000_000)
                return AppRelease(code, root.optString("tag_name"), url, digest, size, root.optString("body").take(12000))
        }
        return null
    }
    internal fun encodeCache(release: AppRelease): String? =
        Json.encodeToString(AppRelease.serializer(), release.copy(notes = ""))
            .takeIf { it.toByteArray().size < 1024 }

    internal fun decodeCache(text: String, debug: Boolean): AppRelease? = runCatching {
        val entry = Json.decodeFromString(AppRelease.serializer(), text)
        val suffix = if (debug) "-debug.apk" else ".apk"
        entry.takeIf {
            it.code > 0 && it.size in 1..250_000_000 && it.digest.matches(Regex("[0-9a-f]{64}")) &&
                it.url.startsWith("https://github.com/admbb/MathBoard-Android/releases/download/") &&
                it.url.endsWith("/MathBoard-" + it.code + "-arm64" + suffix)
        }
    }.getOrNull()

    @Synchronized fun check(context: android.content.Context, force: Boolean = false): AppRelease? {
        val debug = context.packageName.endsWith(".debug")
        val endpoint = if (debug) "releases?per_page=30" else "releases/latest"
        val prefs = context.applicationContext.getSharedPreferences(if (debug) "debug_update_cache" else "app_update_cache", android.content.Context.MODE_PRIVATE)
        val notesFile = File(context.cacheDir, "latest-release-notes.txt")
        fun cache(value: AppRelease, etag: String?, time: Long) {
            val encoded = encodeCache(value)
            // Keep one bounded changelog outside the preferences XML, keyed to the APK.
            runCatching { notesFile.writeText(value.digest + "\n" + value.notes) }
            prefs.edit().remove("release").putString("latest", encoded).putString("etag", etag)
                .putLong("checked_at", time).apply()
        }
        val checked = prefs.getLong("checked_at", 0L)
        val legacy = prefs.getString("release", null)
        val cached = if (legacy != null) {
            val old = runCatching { parse(legacy, debug) }.getOrNull()
            if (old != null) cache(old, prefs.getString("etag", null), checked)
            else prefs.edit().remove("release").remove("etag").apply()
            old
        } else prefs.getString("latest", null)?.let { decodeCache(it, debug) }?.let { entry ->
            val notes = runCatching {
                notesFile.bufferedReader().use { if (it.readLine() == entry.digest) it.readText() else "" }
            }.getOrDefault("")
            entry.copy(notes = notes)
        }
        if (!force && cached != null && isReleaseCacheFresh(System.currentTimeMillis(), checked)) return cached
        val fetched = fetch(client, "https://api.github.com/repos/admbb/MathBoard-Android/$endpoint", cached, prefs.getString("etag", null), debug)
        cache(fetched.payload, fetched.etag, System.currentTimeMillis())
        return fetched.payload
    }
    internal fun fetch(http: OkHttpClient, url: String, cached: AppRelease?, etag: String?, debug: Boolean = false): ReleaseFetch {
        val request = Request.Builder().url(url)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MathBoard-Android/" + BuildConfig.VERSION_NAME)
        etag?.takeIf { cached != null && it.isNotBlank() }?.let { request.header("If-None-Match", it) }
        http.newCall(request.build()).execute().use {
            if (it.code == 304 && cached != null) {
                return ReleaseFetch(cached, it.header("ETag") ?: etag)
            }
            check(it.isSuccessful) { "检查更新失败（${it.code}）" }
            val body = it.body?.string() ?: error("更新信息为空")
            val release = checkNotNull(parse(body, debug)) { "发布信息中没有可验证的安装包" }
            return ReleaseFetch(release, it.header("ETag"))
        }
    }
    fun download(context: android.content.Context, release: AppRelease, register: (Call) -> Unit, progress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val temp = File.createTempFile("download-", ".tmp", dir)
        val target = File(dir, "MathBoard-update.apk")
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            val call = client.newCall(Request.Builder().url(release.url).build())
            register(call)
            call.execute().use { response ->
                check(response.isSuccessful) { "下载失败（${response.code}）" }
                val source = response.body?.byteStream() ?: error("下载内容为空")
                source.use { input -> temp.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024); var total = 0L; var lastPercent = -1
                    while (true) {
                        val n = input.read(buffer); if (n < 0) break
                        total += n; check(total <= release.size) { "更新文件大小异常" }
                        hash.update(buffer, 0, n); output.write(buffer, 0, n)
                        val percent = (total * 100 / release.size).toInt()
                        if (percent != lastPercent) { lastPercent = percent; progress(percent) }
                    }
                    check(total == release.size) { "更新文件下载不完整" }
                } }
            }
            check(hash.digest().joinToString("") { "%02x".format(it) } == release.digest) { "更新文件校验失败" }
            check(temp.renameTo(target) || run { temp.copyTo(target, overwrite = true); temp.delete(); true })
            val pm = context.packageManager
            val flag = android.content.pm.PackageManager.GET_SIGNING_CERTIFICATES
            val apk = pm.getPackageArchiveInfo(target.absolutePath, flag)
            val installed = pm.getPackageInfo(context.packageName, flag)
            val signer = installed.signingInfo?.apkContentsSigners?.singleOrNull()
            if (apk == null || apk.packageName != context.packageName || apk.longVersionCode != release.code ||
                apk.longVersionCode <= installed.longVersionCode || signer == null ||
                apk.signingInfo?.apkContentsSigners?.singleOrNull() != signer) {
                target.delete()
                error("安装包版本、应用 ID 或签名不匹配，已停止更新")
            }
            return target
        } finally { temp.delete() }
    }
}

@Composable
internal fun AppUpdateCard() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("检查最新版本") }
    var release by remember { mutableStateOf<AppRelease?>(null) }
    var busy by remember { mutableStateOf(false) }
    var percent by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    var showNotes by remember { mutableStateOf(false) }
    var downloading by remember { mutableStateOf(false) }
    val currentCall = remember { java.util.concurrent.atomic.AtomicReference<Call?>(null) }
    val cancelled = remember { java.util.concurrent.atomic.AtomicBoolean(false) }
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { cancelled.set(true); currentCall.getAndSet(null)?.cancel() } }
    fun checkUpdate(force: Boolean = false) {
        busy = true; failed = false; message = "正在检查更新…"
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AppUpdates.check(context, force) } }.onSuccess { found ->
                val current = context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode
                release = found?.takeIf { it.code > current }
                message = if (release == null) "当前已是最新版本" else "发现新版本 ${found?.name}"
            }.onFailure { failed = true; message = it.message ?: "检查更新失败" }
            busy = false
        }
    }
    LaunchedEffect(Unit) { checkUpdate() }
    GeminiSectionCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            GeminiSectionTitle("应用更新")
            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.primaryContainer) {
                Text(context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
        GeminiStatusDot(message, when { failed -> MaterialTheme.colorScheme.error; busy || release != null -> MaterialTheme.colorScheme.primary; else -> GeminiTokens.StatusGreen })
        release?.notes?.takeIf { it.isNotBlank() }?.let { TextButton(onClick = { showNotes = true }) { Text("查看更新日志") } }
        if (busy && percent > 0) LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (downloading) OutlinedButton(onClick = { cancelled.set(true); currentCall.get()?.cancel(); message = "正在取消下载…" }) { Text("取消下载") }
            else OutlinedButton(enabled = !busy, onClick = { checkUpdate(force = true) }) { Text("检查更新") }
            release?.let { update ->
                Button(enabled = !busy, onClick = {
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        message = "请允许安装未知应用后返回，再点击下载更新"
                        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                    } else {
                        busy = true; failed = false; downloading = true; cancelled.set(false); percent = 0; message = "正在下载更新…"
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) {
                                AppUpdates.download(context, update, { call -> currentCall.set(call); if (cancelled.get()) call.cancel() }) { p -> launch(Dispatchers.Main) { percent = p } }
                            } }.onSuccess { file ->
                                if (cancelled.get()) { file.delete(); message = "下载已取消" }
                                else {
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
                                    context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                    message = "请在系统安装界面确认更新"
                                }
                            }.onFailure { failed = !cancelled.get(); message = if (!failed) "下载已取消" else it.message ?: "更新失败" }
                            currentCall.set(null); busy = false; downloading = false; percent = 0
                        }
                    }
                }) { Text("下载更新") }
            }
        }
    }
    val notes = release?.notes.orEmpty()
    if (showNotes && notes.isNotBlank()) AlertDialog(
        shape = GeminiTokens.SheetShape, containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerLow,
        onDismissRequest = { showNotes = false },
        title = { Text("更新日志") },
        text = { Text(notes, Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) },
        confirmButton = { TextButton(onClick = { showNotes = false }) { Text("关闭") } })
}
