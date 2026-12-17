package com.mathboard.nativeapp.network

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min

/**
 * On-device Quantized Formula OCR Small Model Manager & ONNX Runtime Engine.
 * - Opt-in download (ZERO APK bloat by default!)
 * - Downloads quantized MixTeX/RapidLaTeXOCR ONNX encoder + decoder + tokenizer (~75 MB)
 *   from allowlisted HTTPS mirrors (hf-mirror.com primary + huggingface.co fallback)
 * - Supports live progress, cancel, delete, and offline greedy LaTeX decoding via ONNX Runtime Mobile.
 */
class LocalFormulaOcrEngine(private val context: Context) {

    enum class ModelState { NOT_INSTALLED, DOWNLOADING, INSTALLED, ERROR }

    data class ModelStatus(
        val state: ModelState = ModelState.NOT_INSTALLED,
        val progressPercent: Int = 0,
        val downloadedBytes: Long = 0L,
        val totalBytes: Long = 0L,
        val sizeBytes: Long = 0L,
        val message: String = ""
    )

    private val modelDir = File(context.filesDir, "models/pix2text-mfr-onnx")
    private val encoderFile = File(modelDir, "encoder_model.onnx")
    private val decoderFile = File(modelDir, "decoder_model.onnx")
    private val tokenizerFile = File(modelDir, "tokenizer.json")

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _status = MutableStateFlow(computeDiskStatus())
    val status: StateFlow<ModelStatus> = _status

    @Volatile
    private var activeCall: Call? = null
    @Volatile
    private var cancelled = false

    private var ortEnv: OrtEnvironment? = null
    private var encSession: OrtSession? = null
    private var decSession: OrtSession? = null
    private var idToToken: Map<Int, String> = emptyMap()
    private var bosId = 0
    private var eosId = 2

    private data class RemoteArtifact(val file: File, val relPath: String)

    // Public zero-auth Pix2Text-MFR ONNX artifacts (verified HTTP 200 on hf-mirror.com & huggingface.co)
    private val repoMirrors = listOf(
        "https://hf-mirror.com/breezedeus/pix2text-mfr/resolve/main/",
        "https://huggingface.co/breezedeus/pix2text-mfr/resolve/main/"
    )

    private val artifacts = listOf(
        RemoteArtifact(tokenizerFile, "tokenizer.json"),
        RemoteArtifact(decoderFile, "decoder_model.onnx"),
        RemoteArtifact(encoderFile, "encoder_model.onnx")
    )

    fun isInstalled(): Boolean =
        encoderFile.exists() && encoderFile.length() > 1_000_000L &&
            decoderFile.exists() && decoderFile.length() > 1_000_000L &&
            tokenizerFile.exists() && tokenizerFile.length() > 1_000L

    fun refreshStatus(): ModelStatus {
        val s = computeDiskStatus()
        if (_status.value.state != ModelState.DOWNLOADING) {
            _status.value = s
        }
        return _status.value
    }

    private fun computeDiskStatus(): ModelStatus {
        return if (isInstalled()) {
            val total = encoderFile.length() + decoderFile.length() + tokenizerFile.length()
            ModelStatus(
                state = ModelState.INSTALLED,
                progressPercent = 100,
                downloadedBytes = total,
                totalBytes = total,
                sizeBytes = total,
                message = "离线公式小模型已就绪"
            )
        } else {
            ModelStatus(state = ModelState.NOT_INSTALLED, message = "默认不下载，按需下载后可离线识公式")
        }
    }

    suspend fun downloadModel() = withContext(Dispatchers.IO) {
        if (_status.value.state == ModelState.DOWNLOADING) return@withContext
        if (isInstalled()) {
            _status.value = computeDiskStatus()
            return@withContext
        }
        cancelled = false
        modelDir.mkdirs()
        _status.value = ModelStatus(state = ModelState.DOWNLOADING, progressPercent = 1, message = "正在连接镜像源…")

        try {
            var completedFiles = 0
            for (art in artifacts) {
                if (cancelled) throw InterruptedException("已取消下载")
                if (art.file.exists() && art.file.length() > 1000L) {
                    completedFiles++
                    continue
                }
                downloadArtifactWithFallback(art, completedFiles, artifacts.size)
                completedFiles++
            }
            if (cancelled) throw InterruptedException("已取消下载")
            _status.value = computeDiskStatus()
        } catch (e: Throwable) {
            cleanupTmpFiles()
            if (cancelled) {
                _status.value = ModelStatus(state = ModelState.NOT_INSTALLED, message = "已取消下载")
            } else {
                _status.value = ModelStatus(
                    state = ModelState.ERROR,
                    message = "下载失败：${e.message?.take(80) ?: "网络异常"}"
                )
            }
        } finally {
            activeCall = null
        }
    }

    fun cancelDownload() {
        cancelled = true
        activeCall?.cancel()
        cleanupTmpFiles()
        _status.value = computeDiskStatus().copy(message = "已取消下载")
    }

    fun deleteModel() {
        closeSessions()
        runCatching { modelDir.deleteRecursively() }
        _status.value = ModelStatus(state = ModelState.NOT_INSTALLED, message = "已删除离线公式模型释放空间")
    }

    private fun downloadArtifactWithFallback(art: RemoteArtifact, index: Int, totalCount: Int) {
        var lastError: Throwable? = null
        for (mirror in repoMirrors) {
            if (cancelled) throw InterruptedException("已取消下载")
            val url = mirror + art.relPath
            val parsed = url.toHttpUrlOrNull() ?: continue
            if (parsed.scheme != "https" || !isAllowedHost(parsed.host)) continue
            val tmp = File(modelDir, "${art.file.name}.tmp")
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", "MathBoardStudio-Android/7.6")
                    .build()
                val call = httpClient.newCall(req)
                activeCall = call
                call.execute().use { res ->
                    if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}")
                    val body = res.body ?: throw IllegalStateException("空响应体")
                    val contentLen = body.contentLength().coerceAtLeast(1L)
                    var readTotal = 0L
                    val buf = ByteArray(32768)
                    FileOutputStream(tmp).use { out ->
                        body.byteStream().use { input ->
                            while (true) {
                                if (cancelled) throw InterruptedException("已取消下载")
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                readTotal += n
                                val filePct = (readTotal * 100L / contentLen).toInt().coerceIn(0, 100)
                                val overallPct = ((index * 100 + filePct) / totalCount).coerceIn(1, 99)
                                _status.value = ModelStatus(
                                    state = ModelState.DOWNLOADING,
                                    progressPercent = overallPct,
                                    downloadedBytes = readTotal,
                                    totalBytes = contentLen,
                                    message = "正在下载 ${art.file.name} (${index + 1}/$totalCount) · $overallPct%"
                                )
                            }
                        }
                    }
                    if (!tmp.renameTo(art.file)) {
                        tmp.copyTo(art.file, overwrite = true)
                        tmp.delete()
                    }
                    return
                }
            } catch (e: Throwable) {
                tmp.delete()
                lastError = e
                if (cancelled) throw e
            }
        }
        throw lastError ?: IllegalStateException("无法连接公式模型下载源")
    }

    private fun cleanupTmpFiles() {
        modelDir.listFiles()?.filter { it.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    @Synchronized
    private fun ensureLoaded() {
        if (encSession != null && decSession != null && idToToken.isNotEmpty()) return
        if (!isInstalled()) throw IllegalStateException("请先在「设置 → 离线公式小模型」中下载模型，或切换为在线 OCR")
        val env = ortEnv ?: OrtEnvironment.getEnvironment().also { ortEnv = it }
        val opts = OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(4)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        }
        encSession = env.createSession(encoderFile.absolutePath, opts)
        decSession = env.createSession(decoderFile.absolutePath, opts)
        loadTokenizer()
    }

    private fun loadTokenizer() {
        val root = JSONObject(tokenizerFile.readText())
        val vocab = root.optJSONObject("model")?.optJSONObject("vocab") ?: root.optJSONObject("vocab")
        val map = HashMap<Int, String>(4096)
        if (vocab != null) {
            val keys = vocab.keys()
            while (keys.hasNext()) {
                val tok = keys.next()
                val id = vocab.optInt(tok, -1)
                if (id >= 0) map[id] = tok
            }
        }
        val added = root.optJSONArray("added_tokens")
        if (added != null) {
            for (i in 0 until added.length()) {
                val obj = added.optJSONObject(i) ?: continue
                val id = obj.optInt("id", -1)
                val content = obj.optString("content", "")
                if (id >= 0) {
                    map[id] = content
                    if (content == "<s>" || content == "[BOS]") bosId = id
                    if (content == "</s>" || content == "[EOS]") eosId = id
                }
            }
        }
        idToToken = map
    }

    suspend fun recognizeBitmap(bitmap: Bitmap): String = withContext(Dispatchers.Default) {
        ensureLoaded()
        val env = ortEnv!!
        val enc = encSession!!
        val dec = decSession!!

        val tensorSize = 384
        val inputData = preprocessBitmap(bitmap, tensorSize)
        val inputName = enc.inputNames.first()
        val pixelTensor = OnnxTensor.createTensor(
            env,
            FloatBuffer.wrap(inputData),
            longArrayOf(1L, 3L, tensorSize.toLong(), tensorSize.toLong())
        )

        pixelTensor.use { px ->
            enc.run(mapOf(inputName to px)).use { encOut ->
                val hidden = encOut[0] as OnnxTensor
                val hiddenShape = hidden.info.shape
                val encSeqLen = if (hiddenShape.size >= 2) hiddenShape[1].coerceAtLeast(1L) else 1L
                val decInputNames = dec.inputNames.toList()
                val encMaskTensor = if (decInputNames.any { it.contains("encoder_attention_mask") }) {
                    val ones = LongArray(encSeqLen.toInt()) { 1L }
                    OnnxTensor.createTensor(env, LongBuffer.wrap(ones), longArrayOf(1L, encSeqLen))
                } else null

                try {
                    val generated = mutableListOf(bosId.toLong())
                    val maxTokens = 160
                    for (step in 0 until maxTokens) {
                        val seqLen = generated.size.toLong()
                        val idsTensor = OnnxTensor.createTensor(
                            env,
                            LongBuffer.wrap(generated.toLongArray()),
                            longArrayOf(1L, seqLen)
                        )
                        val decMaskTensor = if (decInputNames.any { it == "attention_mask" || it == "decoder_attention_mask" }) {
                            val ones = LongArray(generated.size) { 1L }
                            OnnxTensor.createTensor(env, LongBuffer.wrap(ones), longArrayOf(1L, seqLen))
                        } else null
                        val cacheFlagTensor = if (decInputNames.any { it.contains("use_cache") }) {
                            OnnxTensor.createTensor(env, booleanArrayOf(false))
                        } else null

                        val nextToken = try {
                            val feed = LinkedHashMap<String, OnnxTensor>()
                            for (name in decInputNames) {
                                when {
                                    name.contains("input_ids") -> feed[name] = idsTensor
                                    name.contains("encoder_attention_mask") && encMaskTensor != null -> feed[name] = encMaskTensor
                                    (name == "attention_mask" || name == "decoder_attention_mask") && decMaskTensor != null -> feed[name] = decMaskTensor
                                    name.contains("encoder") || name.contains("hidden") -> feed[name] = hidden
                                    name.contains("use_cache") && cacheFlagTensor != null -> feed[name] = cacheFlagTensor
                                }
                            }
                            dec.run(feed).use { decOut ->
                                val logitsTensor = decOut[0] as OnnxTensor
                                val shape = logitsTensor.info.shape
                                val vocabSize = shape.last().toInt().coerceAtLeast(1)
                                val fb = logitsTensor.floatBuffer
                                val totalFloats = fb.remaining()
                                val offset = (totalFloats - vocabSize).coerceAtLeast(0)
                                var bestIdx = 0
                                var bestVal = Float.NEGATIVE_INFINITY
                                for (i in 0 until vocabSize) {
                                    val v = fb.get(offset + i)
                                    if (v > bestVal) {
                                        bestVal = v
                                        bestIdx = i
                                    }
                                }
                                bestIdx
                            }
                        } finally {
                            idsTensor.close()
                            decMaskTensor?.close()
                            cacheFlagTensor?.close()
                        }
                        if (nextToken == eosId) break
                        generated.add(nextToken.toLong())
                    }
                    decodeTokens(generated.drop(1).map { it.toInt() })
                } finally {
                    encMaskTensor?.close()
                }
            }
        }
    }

    private fun preprocessBitmap(src: Bitmap, targetSize: Int): FloatArray {
        val scaled = Bitmap.createScaledBitmap(src, targetSize, targetSize, true)
        val pixels = IntArray(targetSize * targetSize)
        scaled.getPixels(pixels, 0, targetSize, 0, 0, targetSize, targetSize)
        if (scaled !== src) scaled.recycle()

        val plane = targetSize * targetSize
        val out = FloatArray(3 * plane)
        for (i in 0 until plane) {
            val c = pixels[i]
            val r = (Color.red(c) / 255f - 0.5f) / 0.5f
            val g = (Color.green(c) / 255f - 0.5f) / 0.5f
            val b = (Color.blue(c) / 255f - 0.5f) / 0.5f
            out[i] = r
            out[plane + i] = g
            out[2 * plane + i] = b
        }
        return out
    }

    private fun decodeTokens(ids: List<Int>): String {
        val sb = StringBuilder()
        for (id in ids) {
            val tok = idToToken[id] ?: continue
            if (tok.startsWith("<") && tok.endsWith(">")) continue
            sb.append(tok.replace("Ġ", " ").replace("▁", " "))
        }
        return sb.toString().trim()
            .replace(Regex("^\\$\\$|\\$\\$$"), "")
            .replace(Regex("^\\\\\\[|\\\\\\]$"), "")
            .trim()
            .ifBlank { throw IllegalStateException("未识别到清晰公式，请放大选区或切换在线 OCR") }
    }

    fun closeSessions() {
        runCatching { encSession?.close() }; encSession = null
        runCatching { decSession?.close() }; decSession = null
    }

    companion object {
        private val ALLOWED_HOSTS = listOf("hf-mirror.com", "huggingface.co", "hf.co", "modelscope.cn", "aliyuncs.com")
        fun isAllowedHost(host: String): Boolean {
            val h = host.lowercase()
            return ALLOWED_HOSTS.any { h == it || h.endsWith(".$it") }
        }
    }
}
