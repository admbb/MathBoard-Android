package com.mathboard.nativeapp.network

import android.content.Context
import com.mathboard.nativeapp.model.TeachingStage
import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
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
import java.util.concurrent.TimeUnit

/**
 * Native Kotlin Orca AI Math Assistant with:
 * - Real SSE streaming (Doubao / OpenAI `stream: true` & Gemini `streamGenerateContent?alt=sse`)
 * - Kotlin Flow 32ms UI-throttled emission for zero-jank 90Hz Compose rendering
 * - Multimodal Bitmap attachments (canvas snapshot / lasso crop / gallery photo)
 * - Provider-specific credentials and explicit attachment support
 */
class OrcaAiClient(
    private val ocrClient: OnlineOcrClient,
    private val lanClient: OrcaLanRpcClient?,
    private val prompts: com.mathboard.nativeapp.storage.SettingsRepository
) : TutorClient {

    private val httpClient = com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .readTimeout(120, TimeUnit.SECONDS)
        .build()

    override fun getActiveProvider(): String = ocrClient.getProvider()
    override fun setActiveProvider(provider: String) = ocrClient.setActiveProvider(provider)
    override fun getModel(provider: String): String = ocrClient.getModel(provider)

    override fun hasApiKey(provider: String): Boolean =
        if (provider == "orca_lan") lanClient?.isConfigured() == true
        else ocrClient.getApiKey(provider).isNotBlank()

    override fun isLanConfigured(): Boolean = lanClient?.isConfigured() == true
    override fun lanRevision() = lanClient?.configurationRevision ?: 0
    override suspend fun checkLanReady() = lanClient?.checkReady() == true
    override fun resetSession() { lanClient?.resetSession() }
    override fun supportsImages(provider: String) = OnlineOcrClient.supportsImages(provider, getModel(provider))

    private fun tutorRequest(
        provider: String, question: String, attachments: List<Bitmap>,
        history: List<Pair<String, String>>, stage: TeachingStage, systemPrompt: String
    ): Request {
        val apiKey = ocrClient.getApiKey(provider)

        require(apiKey.isNotBlank()) { "请先在设置 → 在线 AI 配置密钥" }
        val model = ocrClient.getModel(provider)
        val baseUrl = ocrClient.getBaseUrl(provider)
        val isGemini = provider == "gemini"
        require(attachments.isEmpty() || supportsImages(provider)) { "当前模型仅支持文字，请切换至 DeepSeek Flash 或其他视觉模型" }
        val encodedImages = attachments.map { Base64.encodeToString(encodeAttachment(it), Base64.NO_WRAP) }

        val endpoint = when {
            isGemini -> "$baseUrl/v1beta/models/$model:streamGenerateContent?alt=sse"
            baseUrl.endsWith("/chat/completions") -> baseUrl
            else -> "$baseUrl/chat/completions"
        }

        val bodyJson = tutorBody(isGemini, model, stage, question, history, encodedImages, systemPrompt)
        return Request.Builder()
            .url(endpoint)
            .header("Accept", "text/event-stream")
            .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .apply {
                if (isGemini) header("x-goog-api-key", apiKey)
                else header("Authorization", "Bearer $apiKey")
            }
            .build()
    }

    override fun streamMathTutor(
        question: String,
        attachments: List<Bitmap>,
        providerOverride: String?,
        history: List<Pair<String, String>>,
        stage: TeachingStage
    ): Flow<TutorUpdate> = channelFlow {
        val provider = providerOverride ?: ocrClient.getProvider()

        val custom = prompts.customStagePrompt(stage.name)
        val extra = prompts.extraSystemPrompt
        if (provider == "orca_lan") {
            val lan = lanClient ?: throw IllegalStateException("局域网直连客户端未初始化")
            lan.streamChat(question, attachments, stage, custom, extra).collect { send(it) }
            return@channelFlow
        }

        val req = tutorRequest(provider, question, attachments, history, stage,
            stage.effectiveSystemPrompt(custom, extra))
        val isGemini = provider == "gemini"
        val answer = StringBuilder()
        var lastEmitMs = 0L
        var thinking = false
        val call = httpClient.newCall(req)
        // Cancel the blocking OkHttp read even if no more SSE events arrive.
        val watcher = launch(start = CoroutineStart.UNDISPATCHED) {
            try { awaitCancellation() } finally { call.cancel() }
        }
        try {
            call.execute().use { res ->
                check(res.isSuccessful) { "AI 请求失败 (HTTP ${res.code})，请检查模型、密钥与额度" }
                val reader = res.body?.charStream()?.buffered() ?: error("响应体为空")
                while (true) {
                    val line = reader.readLine()?.trim() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload == "[DONE]") break
                    if (payload.isBlank()) continue
                    val (reasoning, content) = parseDelta(payload, isGemini)
                    if (reasoning && answer.isEmpty() && !thinking) {
                        thinking = true
                        send(TutorUpdate(status = "正在思考…"))
                    }
                    if (content.isEmpty()) continue
                    answer.append(content)
                    val now = System.currentTimeMillis()
                    if (now - lastEmitMs >= 32L) {
                        send(TutorUpdate(answer.toString()))
                        lastEmitMs = now
                    }
                }
            }
            check(answer.isNotBlank()) { "模型没有返回正文，请检查模型设置后重试" }
            send(TutorUpdate(answer.toString()))
        } finally {
            watcher.cancel()
        }
    }.flowOn(Dispatchers.IO)

    companion object {
        internal fun tutorBody(
            isGemini: Boolean, model: String, stage: TeachingStage, question: String,
            history: List<Pair<String, String>>, encodedImages: List<String>,
            systemPromptOverride: String? = null
        ): JSONObject {
            val sysPrompt = systemPromptOverride?.takeIf { it.isNotBlank() } ?: stage.systemPrompt
            return if (isGemini) {
                val contents = JSONArray()
                for ((role, text) in history.takeLast(6)) {
                    val gRole = if (role == "assistant") "model" else "user"
                    contents.put(
                        JSONObject()
                            .put("role", gRole)
                            .put("parts", JSONArray().put(JSONObject().put("text", text)))
                    )
                }
                val parts = JSONArray().put(JSONObject().put("text", question))
                for (b64 in encodedImages) {
                    parts.put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", b64)))
                }
                contents.put(JSONObject().put("role", "user").put("parts", parts))
                JSONObject().put("contents", contents)
                    .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", sysPrompt))))
            } else {
                val msgs = JSONArray()
                    .put(JSONObject().put("role", "system").put("content", sysPrompt))
                for ((role, text) in history.takeLast(6)) {
                    msgs.put(JSONObject().put("role", role).put("content", text))
                }
                if (encodedImages.isEmpty()) {
                    msgs.put(JSONObject().put("role", "user").put("content", question))
                } else {
                    val userContent = JSONArray().put(JSONObject().put("type", "text").put("text", question))
                    for (b64 in encodedImages) {
                        userContent.put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64,$b64")))
                    }
                    msgs.put(JSONObject().put("role", "user").put("content", userContent))
                }
                JSONObject()
                    .put("model", model)
                    .put("stream", true)
                    .put("messages", msgs)
            }
        }

        internal fun parseDelta(payload: String, gemini: Boolean): Pair<Boolean, String> {
            val json = JSONObject(payload)
            check(json.isNull("error")) { "服务端返回流式错误，请检查模型设置或额度" }
            if (gemini) {
                val parts = json.optJSONArray("candidates")?.optJSONObject(0)
                    ?.optJSONObject("content")?.optJSONArray("parts") ?: return false to ""
                val text = buildString {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (!part.optBoolean("thought") && !part.isNull("text")) append(part.optString("text"))
                    }
                }
                return false to text
            }
            val choice = json.optJSONArray("choices")?.optJSONObject(0) ?: return false to ""
            val delta = choice.optJSONObject("delta") ?: choice.optJSONObject("message") ?: return false to ""
            return (!delta.isNull("reasoning_content") && delta.optString("reasoning_content").isNotBlank()) to
                (if (delta.isNull("content")) "" else delta.optString("content"))
        }
    }

    suspend fun askMathTutor(question: String, canvasSnapshot: Bitmap? = null): String {
        var latest = ""
        val list = if (canvasSnapshot != null) listOf(canvasSnapshot) else emptyList()
        streamMathTutor(question, list).collect { latest = it.text }
        return latest
    }
}

class LanSyncClient(context: Context) {

    private val prefs = com.mathboard.nativeapp.storage.SettingsRepository(context.applicationContext).sync
    private val httpClient = com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .followSslRedirects(false)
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
