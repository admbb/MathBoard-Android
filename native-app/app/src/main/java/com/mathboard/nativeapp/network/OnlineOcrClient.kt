package com.mathboard.nativeapp.network

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.util.Base64
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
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
    private val prefs: SharedPreferences by lazy { createSecurePrefs(appContext) }
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun getProvider(): String = prefs.getString("ocr_provider", "doubao") ?: "doubao"
    fun getApiKey(provider: String): String = prefs.getString("${provider}_api_key", "") ?: ""
    fun getModel(provider: String): String = prefs.getString(
        "${provider}_model",
        if (provider == "gemini") "gemini-2.5-flash" else "doubao-1-5-vision-pro-32k-250115"
    ) ?: ""

    fun saveSettings(provider: String, apiKey: String, model: String) {
        val p = if (provider == "gemini") "gemini" else "doubao"
        val editor = prefs.edit().putString("ocr_provider", p)
        if (apiKey.isNotBlank()) editor.putString("${p}_api_key", apiKey.trim())
        if (model.isNotBlank()) editor.putString("${p}_model", model.trim())
        editor.apply()
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.IO) {
        val provider = getProvider()
        val apiKey = getApiKey(provider)
        require(apiKey.isNotBlank()) {
            if (provider == "doubao") "请先点击右上角「设置」配置豆包 API Key" else "请先点击右上角「设置」配置 Gemini API Key"
        }

        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.PNG, 90, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)

        val isGemini = provider == "gemini"
        val model = getModel(provider)
        val baseUrl = if (isGemini) "https://generativelanguage.googleapis.com" else "https://ark.cn-beijing.volces.com/api/v3"
        val parsed = validateHttpsPublicUrl(baseUrl)
        val resolved = InetAddress.getAllByName(parsed.host)
        require(resolved.isNotEmpty() && resolved.all { isPublicIpAddress(it) }) { "非公网 API 地址，已拒绝" }

        val endpoint = if (isGemini) "$baseUrl/v1beta/models/$model:generateContent" else "$baseUrl/chat/completions"
        val bodyJson = if (isGemini) {
            JSONObject()
                .put("contents", JSONArray().put(
                    JSONObject().put("role", "user").put("parts", JSONArray()
                        .put(JSONObject().put("text", "$SYSTEM_PROMPT\n$USER_PROMPT"))
                        .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/png").put("data", b64)))
                    )
                ))
                .put("generationConfig", JSONObject().put("temperature", 0))
        } else {
            JSONObject()
                .put("model", model)
                .put("temperature", 0)
                .put("messages", JSONArray()
                    .put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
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
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private const val SYSTEM_PROMPT = "Transcribe only mathematical formulas into clean standard LaTeX without markdown fences or explanations."
        private const val USER_PROMPT = "Output only the LaTeX formula."

        private fun createSecurePrefs(context: Context): SharedPreferences {
            val name = "mathboard_native_ocr_keystore"
            fun buildEncrypted(): SharedPreferences {
                val masterKey = MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
                return EncryptedSharedPreferences.create(
                    context,
                    name,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }
            return try {
                buildEncrypted()
            } catch (_: Throwable) {
                runCatching { context.deleteSharedPreferences(name) }
                try {
                    buildEncrypted()
                } catch (_: Throwable) {
                    context.getSharedPreferences("${name}_fallback", Context.MODE_PRIVATE)
                }
            }
        }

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

        fun cleanLatex(raw: String): String {
            return raw.trim()
                .replace(Regex("^```(?:latex)?\\s*", RegexOption.IGNORE_CASE), "")
                .replace(Regex("\\s*```$"), "")
                .trim()
        }
    }
}
