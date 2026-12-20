package com.mathboard.nativeapp.network

import android.content.Context
import com.mathboard.nativeapp.storage.PreferenceBank
import android.graphics.Bitmap
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * Native Kotlin Online OCR Client (Doubao Volcano Ark & Gemini Vision).
 * API keys are stored strictly in Android Keystore EncryptedSharedPreferences (AES-256-GCM).
 */
class OnlineOcrClient(context: Context) {

    private val appContext: Context = context.applicationContext
    private val prefs: PreferenceBank.Section? by lazy { runCatching { SecureCredentialStore.open(appContext).section("cloud") }.getOrNull() }
    val secureStorageAvailable: Boolean get() = prefs != null
    private val revision = androidx.compose.runtime.mutableIntStateOf(0)
    private val httpClient: OkHttpClient = com.mathboard.nativeapp.network.SharedHttpClient.base.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    private val active by lazy { androidx.compose.runtime.mutableStateOf(prefs?.getString("ocr_provider", "doubao") ?: "doubao") }
    fun getProvider(): String {
        revision.intValue
        return active.value
    }
    fun getApiKey(provider: String): String = prefs?.getString("${provider}_api_key", "").orEmpty()
    fun getModel(provider: String): String = prefs?.getString("${provider}_model", null).orEmpty()
        .ifBlank { defaultModelFor(provider) }

    fun modelIds(provider: String): List<String> {
        revision.intValue
        return mergeIds(builtInModels(provider) + getModel(provider),
            prefs?.getString(provider + "_models", "").orEmpty())
    }

    fun selectModel(provider: String, ids: List<String>, selected: String) {
        require(provider in onlineProviders)
        val editor = prefs?.edit() ?: return
        val all = (builtInModels(provider) + ids).distinct()
        editor.putString(provider + "_models", all.joinToString("\n"))
            .putString(provider + "_model", selected.takeIf { it in all } ?: all.first()).apply()
        revision.intValue++
    }

    fun getBaseUrl(provider: String): String = when (provider) {
        "deepseek" -> "https://api.deepseek.com"
        "gemini" -> "https://generativelanguage.googleapis.com"
        "doubao" -> "https://ark.cn-beijing.volces.com/api/v3"
        else -> error("未知在线服务")
    }

    fun saveSettings(provider: String, apiKey: String, model: String) {
        val editor = prefs?.edit()
        if (editor == null) {
            if (provider == "orca_lan") active.value = provider
            return
        }
        if (provider != "orca_lan") {
            require(provider in onlineProviders)
            if (apiKey.isNotBlank()) editor.putString("${provider}_api_key", apiKey.trim())
            val selected = model.trim().ifBlank { defaultModelFor(provider) }
            editor.putString(provider + "_models", (modelIds(provider) + selected).distinct().joinToString("\n"))
            editor.putString(provider + "_model", selected)
        }
        editor.putString("ocr_provider", provider).apply()
        revision.intValue++
        active.value = provider
    }

    fun setActiveProvider(provider: String) = saveSettings(provider, "", getModel(provider))

    fun visionProvider(): String? {
        val current = getProvider()
        return (listOf(current) + onlineProviders.keys).firstOrNull {
            it in onlineProviders && supportsImages(it, getModel(it)) && getApiKey(it).isNotBlank()
        }
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val systemPrompt = com.mathboard.nativeapp.storage.SettingsRepository(appContext)
            .customOcrPrompt.trim().ifEmpty { DEFAULT_SYSTEM_PROMPT }
        val provider = visionProvider() ?: error("请配置豆包、Gemini 或 DeepSeek Flash 视觉模型，或切换离线识别")
        val apiKey = getApiKey(provider)
        val b64 = Base64.encodeToString(encodeAttachment(bitmap), Base64.NO_WRAP)

        val isGemini = provider == "gemini"
        val model = getModel(provider)
        val baseUrl = getBaseUrl(provider).trimEnd('/')
        val parsed = validateHttpsPublicUrl(baseUrl)
        val resolved = InetAddress.getAllByName(parsed.host)
        require(resolved.isNotEmpty() && resolved.all { isPublicIpAddress(it) }) { "非公网 API 地址，已拒绝" }

        val endpoint = if (isGemini) "$baseUrl/v1beta/models/$model:generateContent" else "$baseUrl/chat/completions"
        val bodyJson = if (isGemini) {
            JSONObject()
                .put("contents", JSONArray().put(
                    JSONObject().put("role", "user").put("parts", JSONArray()
                        .put(JSONObject().put("text", "$systemPrompt\n$USER_PROMPT"))
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", b64)))
                    )
                ))
                .put("generationConfig", JSONObject().put("temperature", 0))
        } else {
            JSONObject()
                .put("model", model)
                .put("temperature", 0)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", systemPrompt))
                    .put(JSONObject().put("role", "user").put("content", JSONArray()
                        .put(JSONObject().put("type", "text").put("text", USER_PROMPT))
                        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/png;base64,$b64")))
                    ))
                )
        }

        val req = Request.Builder()
            .url(endpoint)
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Content-Type", "application/json")
            .apply {
                if (isGemini) header("x-goog-api-key", apiKey)
                else header("Authorization", "Bearer $apiKey")
            }
            .build()

        httpClient.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("OCR 服务返回 HTTP ${res.code}")
            val json = JSONObject(res.body?.string().orEmpty())
            val raw = if (isGemini) {
                val parts = json.optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
                buildString {
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            append(parts.optJSONObject(i)?.optString("text", "") ?: "")
                        }
                    }
                }
            } else {
                json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content", "").orEmpty()
            }
            cleanLatex(raw).ifBlank { throw IllegalStateException("未识别到公式内容") }
        }
    }

    companion object {
        val onlineProviders = mapOf("doubao" to "豆包", "gemini" to "Gemini", "deepseek" to "DeepSeek")

        fun builtInModels(provider: String) = if (provider == "deepseek")
            listOf("deepseek-flash", "deepseek-v4-pro") else listOf(defaultModelFor(provider))

        internal fun mergeIds(previous: List<String>, input: String): List<String> =
            (previous + input.split(',', '，', ';', '；', '\n', '\r').map { it.trim() })
                .filter { it.isNotBlank() }.distinct()

        fun defaultModelFor(provider: String): String = when (provider) {
            "deepseek" -> "deepseek-flash"
            "gemini" -> "gemini-2.5-flash"
            "doubao" -> "doubao-1-5-vision-pro-32k-250115"
            else -> ""
        }

        fun supportsImages(provider: String, model: String) = provider != "deepseek" ||
            model in setOf("deepseek-flash", "deepseek-v4-flash", "deepseek-v4-flash-vision-exp")

        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        const val DEFAULT_SYSTEM_PROMPT = "Transcribe only mathematical formulas into clean standard LaTeX without markdown fences or explanations."
        private const val USER_PROMPT = "Output only the LaTeX formula."

        fun validateHttpsPublicUrl(raw: String): okhttp3.HttpUrl {
            val u = raw.trim().toHttpUrlOrNull() ?: throw IllegalArgumentException("API 地址无效")
            val host = u.host.lowercase()
            require(u.scheme == "https" && host.isNotEmpty() && host != "localhost" && !host.endsWith(".local")) {
                "仅允许公网 HTTPS 地址"
            }
            return u
        }

        fun isPublicIpAddress(addr: InetAddress): Boolean {
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress || addr.isMulticastAddress) return false
            if (addr is Inet4Address) {
                val a = addr.address[0].toInt() and 0xFF
                val c = addr.address[1].toInt() and 0xFF
                if (a == 0 || a == 10 || a == 127 || a >= 224) return false
                if (a == 100 && c in 64..127) return false
                if (a == 169 && c == 254) return false
                if (a == 172 && c in 16..31) return false
                if (a == 192 && c == 168) return false
                return true
            }
            if (addr is Inet6Address) {
                return ((addr.address[0].toInt() and 0xFF) and 0xFE) != 0xFC
            }
            return false
        }

        fun cleanLatex(raw: String): String = com.mathboard.nativeapp.math.LatexNormalizer.normalize(raw)
    }
}
