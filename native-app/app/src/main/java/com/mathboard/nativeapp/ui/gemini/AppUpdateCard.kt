package com.mathboard.nativeapp.ui.gemini

import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

internal data class AppRelease(val code: Long, val name: String, val url: String, val digest: String, val size: Long)

internal object AppUpdates {
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.MINUTES).build()
    fun parse(json: String): AppRelease? {
        val root = JSONObject(json)
        val assets = root.getJSONArray("assets")
        for (i in 0 until assets.length()) {
            val asset = assets.getJSONObject(i)
            val code = Regex("^MathBoard-([0-9]+)-arm64\\.apk$").matchEntire(asset.optString("name"))?.groupValues?.get(1)?.toLongOrNull() ?: continue
            val digest = asset.optString("digest").removePrefix("sha256:")
            val url = asset.optString("browser_download_url")
            val size = asset.optLong("size")
            if (digest.matches(Regex("[0-9a-f]{64}")) && url.startsWith("https://github.com/admbb/MathBoard-Android/releases/download/") && size in 1..250_000_000)
                return AppRelease(code, root.optString("tag_name"), url, digest, size)
        }
        return null
    }
    fun check(): AppRelease? {
        client.newCall(Request.Builder().url("https://api.github.com/repos/admbb/MathBoard-Android/releases/latest")
            .header("Accept", "application/vnd.github+json").build()).execute().use {
            check(it.isSuccessful) { "检查更新失败（${it.code}）" }
            return parse(it.body?.string() ?: error("更新信息为空"))
        }
    }
    fun download(context: android.content.Context, release: AppRelease, progress: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val temp = File(dir, "download.tmp")
        val target = File(dir, "MathBoard-update.apk")
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url(release.url).build()).execute().use { response ->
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
    fun checkUpdate() {
        busy = true; failed = false; message = "正在检查更新…"
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { AppUpdates.check() } }.onSuccess { found ->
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
            Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                Text(context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty(),
                    Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
            }
        }
        GeminiStatusDot(message, when { failed -> MaterialTheme.colorScheme.error; busy || release != null -> MaterialTheme.colorScheme.primary; else -> GeminiTokens.StatusGreen })
        if (busy && percent > 0) LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(enabled = !busy, onClick = { checkUpdate() }) { Text("检查更新") }
            release?.let { update ->
                Button(enabled = !busy, onClick = {
                    if (!context.packageManager.canRequestPackageInstalls()) {
                        message = "请允许安装未知应用后返回，再点击下载更新"
                        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")))
                    } else {
                        busy = true; percent = 0; message = "正在下载更新…"
                        scope.launch {
                            runCatching { withContext(Dispatchers.IO) {
                                AppUpdates.download(context, update) { p -> launch(Dispatchers.Main) { percent = p } }
                            } }.onSuccess { file ->
                                val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", file)
                                context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                                message = "请在系统安装界面确认更新"
                            }.onFailure { failed = true; message = it.message ?: "更新失败" }
                            busy = false; percent = 0
                        }
                    }
                }) { Text("下载更新") }
            }
        }
    }
}
