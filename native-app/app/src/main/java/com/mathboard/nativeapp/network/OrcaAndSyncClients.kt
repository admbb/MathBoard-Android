package com.mathboard.nativeapp.network

import android.content.Context
import android.graphics.Bitmap
import android.util.Base64
import com.mathboard.nativeapp.rust.RustMathCore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.ByteArrayOutputStream
import java.io.InputStreamReader
import java.util.concurrent.TimeUnit

/**
 * Native Kotlin Orca AI Math Assistant with:
 * - Real SSE streaming (Doubao / OpenAI `stream: true` & Gemini `streamGenerateContent?alt=sse`)
 * - Kotlin Flow 32ms UI-throttled emission for zero-jank 90Hz Compose rendering
 * - Multimodal Bitmap attachments (canvas snapshot / lasso crop / gallery photo)
 * - Graceful offline Rust math streaming demo when no API key is configured yet
 */
class OrcaAiClient(
    private val ocrClient: OnlineOcrClient,
    private val lanClient: OrcaLanRpcClient? = null
) {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    fun getActiveProvider(): String = ocrClient.getProvider()
    fun hasApiKey(provider: String = ocrClient.getProvider()): Boolean =
        if (provider == "orca_lan") lanClient?.isConfigured() == true
        else ocrClient.getApiKey(provider).isNotBlank()

    fun isLanConfigured(): Boolean = lanClient?.isConfigured() == true
    fun getLanEndpointLabel(): String = lanClient?.getConfig()?.let { "${it.host}:${it.port}" }.orEmpty()

    /**
     * Stage 2: Flow-throttled SSE streaming (or direct LAN Orca WebSocket NaCl E2EE RPC)
     * returning progressively accumulated Markdown text.
     */
    fun streamMathTutor(
        question: String,
        attachments: List<Bitmap> = emptyList(),
        providerOverride: String? = null
    ): Flow<String> = channelFlow {
        val provider = providerOverride ?: ocrClient.getProvider()

        if (provider == "orca_lan") {
            val lan = lanClient ?: throw IllegalStateException("局域网直连客户端未初始化")
            lan.streamChat(question).collect { send(it) }
            return@channelFlow
        }

        val apiKey = ocrClient.getApiKey(provider)

        // If user hasn't configured an API Key yet, run local Rust math streaming demo
        if (apiKey.isBlank()) {
            streamOfflineRustDemo(question) { accumulated -> send(accumulated) }
            return@channelFlow
        }

        val model = ocrClient.getModel(provider)
        val isGemini = provider == "gemini"
        val encodedImages = attachments.map { bmp ->
            val baos = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.PNG, 85, baos)
            Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        }

        val sysPrompt = "你是 MathBoard Studio 的数学教学助手 AI。请用结构化 Markdown 与简洁清晰的中文分步解答；独立数学公式请使用 $$...$$ 块级 LaTeX 书写，方便直接排版渲染。"
        val endpoint = if (isGemini) {
            "https://generativelanguage.googleapis.com/v1beta/models/$model:streamGenerateContent?alt=sse"
        } else {
            "https://ark.cn-beijing.volces.com/api/v3/chat/completions"
        }

        val bodyJson = if (isGemini) {
            val parts = JSONArray().put(JSONObject().put("text", "$sysPrompt\n\n用户问题：$question"))
            for (b64 in encodedImages) {
                parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", b64)))
            }
            JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", parts)))
        } else {
            val userContent = JSONArray().put(JSONObject().put("type", "text").put("text", question))
            for (b64 in encodedImages) {
                userContent.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64,$b64")))
            }
            JSONObject()
                .put("model", model)
                .put("stream", true)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", sysPrompt))
                    .put(JSONObject().put("role", "user").put("content", userContent))
                )
        }

        val req = Request.Builder()
            .url(endpoint)
            .header("Accept", "text/event-stream")
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .apply {
                if (isGemini) header("x-goog-api-key", apiKey)
                else header("Authorization", "Bearer $apiKey")
            }
            .build()

        val acc = StringBuilder()
        var lastEmitMs = 0L
        val throttleMs = 32L // ~30fps throttled emission to keep 90Hz Compose silky smooth

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) {
                throw IllegalStateException("AI 流式请求失败 (HTTP ${res.code})")
            }
            val body = res.body ?: throw IllegalStateException("响应体为空")
            BufferedReader(InputStreamReader(body.byteStream(), Charsets.UTF_8)).use { reader ->
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("data:")) continue
                    val payload = trimmed.removePrefix("data:").trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue

                    val delta = extractDelta(payload, isGemini)
                    if (delta.isNotEmpty()) {
                        acc.append(delta)
                        val now = System.currentTimeMillis()
                        if (now - lastEmitMs >= throttleMs) {
                            send(acc.toString())
                            lastEmitMs = now
                        }
                    }
                }
            }
        }
        // Final flush
        if (acc.isNotEmpty()) {
            send(acc.toString())
        }
    }.flowOn(Dispatchers.IO)

    private fun extractDelta(payload: String, isGemini: Boolean): String {
        return runCatching {
            val json = JSONObject(payload)
            if (isGemini) {
                val parts = json.optJSONArray("candidates")
                    ?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")
                buildString {
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
                        }
                    }
                }
            } else {
                val choice = json.optJSONArray("choices")?.optJSONObject(0)
                choice?.optJSONObject("delta")?.optString("content", "")
                    ?: choice?.optJSONObject("message")?.optString("content", "")
                    ?: ""
            }
        }.getOrDefault("")
    }

    private suspend fun streamOfflineRustDemo(question: String, onEmit: suspend (String) -> Unit) {
        val exprMatch = Regex("([x0-9\\s\\+\\-\\*\\/\\^\\(\\)]+)").findAll(question)
            .map { it.value.trim() }
            .firstOrNull { it.contains("x") && it.length >= 3 }
            ?: "x^2 - 2*x - 3"

        val deriv = RustMathCore.derivative(exprMatch).getOrElse { "2x - 2" }
        val roots = RustMathCore.solveRoots(exprMatch).getOrDefault(emptyList())
        val rootStr = if (roots.isEmpty()) "无实数根" else roots.joinToString(", ") { "%.2f".format(it) }

        val fullReply = buildString {
            append("### 离线 Rust 数学引擎即时分析\n\n")
            append("你尚未在 **右上角设置** 中配置云端豆包 / Gemini API Key，当前已自动切换为 **本地 Rust 引擎流式演示模式**。\n\n")
            append("针对表达式 `$exprMatch`，本地符号引擎计算如下：\n\n")
            append("$$\n\\frac{d}{dx}\\left($exprMatch\\right) = $deriv\n$$\n\n")
            append("- **实数零点**：`x = $rootStr`\n")
            append("- **可视化建议**：点击下方公式卡片的 **「发到 GeoGebra」** 即可在内置离线 2D/3D 引擎中实时拖动参数演示。\n\n")
            append("> 提示：配置豆包或 Gemini API Key 后，即可解锁多模态拍照识题与云端 SSE 实时流式解答。")
        }

        val acc = StringBuilder()
        var idx = 0
        while (idx < fullReply.length) {
            val step = minOf(6, fullReply.length - idx)
            acc.append(fullReply.substring(idx, idx + step))
            idx += step
            onEmit(acc.toString())
            delay(28L)
        }
    }

    suspend fun askMathTutor(question: String, canvasSnapshot: Bitmap? = null): String {
        var latest = ""
        val list = if (canvasSnapshot != null) listOf(canvasSnapshot) else emptyList()
        streamMathTutor(question, list).collect { latest = it }
        return latest
    }
}

class LanSyncClient(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences("mathboard_lan_sync", Context.MODE_PRIVATE)
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun getServerUrl(): String = prefs.getString("sync_url", "https://") ?: "https://"

    fun saveServerUrl(url: String) {
        prefs.edit().putString("sync_url", url.trim().trimEnd('/')).apply()
    }

    suspend fun pushNotebookJson(docId: String, jsonPayload: String): String = withContext(Dispatchers.IO) {
        val base = getServerUrl()
        require(base.startsWith("https://")) { "同步地址请使用安全的 HTTPS 地址（例如局域网反向代理或 Homelab HTTPS）" }
        val req = Request.Builder()
            .url("$base/api/sync/notebooks/$docId")
            .put(jsonPayload.toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("同步上传失败 (HTTP ${res.code})")
            "已同步上传至服务器"
        }
    }

    suspend fun pullNotebookJson(docId: String): String = withContext(Dispatchers.IO) {
        val base = getServerUrl()
        require(base.startsWith("https://")) { "同步地址请使用安全的 HTTPS 地址" }
        val req = Request.Builder().url("$base/api/sync/notebooks/$docId").get().build()
        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("同步拉取失败 (HTTP ${res.code})")
            res.body?.string().orEmpty()
        }
    }
}
