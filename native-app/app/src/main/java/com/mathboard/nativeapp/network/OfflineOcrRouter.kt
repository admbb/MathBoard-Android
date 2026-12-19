package com.mathboard.nativeapp.network

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import com.mathboard.nativeapp.ink.InkRasterizer
import com.mathboard.nativeapp.storage.SettingsRepository
import java.io.*
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.*

enum class OfflineOcrKind(val title: String) {
    PIX2TEXT_15("Pix2Text 1.5"),
    PADDLE_VL_09B("PaddleOCR-VL"),
}

enum class OcrTaskMode(val label: String) {
    FORMULA("公式"),
    MIXED_PROBLEM("整题混排"),
    TABLE("表格"),
}

data class ModelStatus(
    val ready: Boolean = false,
    val busy: Boolean = false,
    val percent: Int = 0,
    val message: String = "",
    val bytes: Long = 0,
    val total: Long = 0,
)

interface OfflineOcrEngine {
    val kind: OfflineOcrKind
    val status: StateFlow<ModelStatus>

    suspend fun downloadModel()

    fun cancelDownload()

    suspend fun deleteModel()

    suspend fun recognize(bitmap: Bitmap, mode: OcrTaskMode): String

    fun releaseSession()
}

internal data class Artifact(val name: String, val uri: String, val length: Long, val sha: String)

internal abstract class ManagedOcr(
    context: Context,
    final override val kind: OfflineOcrKind,
    folder: String,
) : OfflineOcrEngine {
    protected val dir = File(context.filesDir, "models/$folder")
    protected abstract val assets: List<Artifact>

    private companion object {
        val gates = OfflineOcrKind.entries.associateWith { Mutex() }
    }

    private val gate = gates.getValue(kind)
    private val state = MutableStateFlow(ModelStatus())
    override val status = state.asStateFlow()
    @Volatile private var call: Call? = null
    @Volatile private var cancelled = false
    private val client =
        SharedHttpClient.base
            .newBuilder()
            .connectTimeout(12, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .followRedirects(false)
            .build()

    protected fun refresh(error: String = "") {
        val list = assets
        val ready = error.isEmpty() && list.all { File(dir, it.name).length() == it.length }
        val bytes = dir.listFiles()?.sumOf { it.length() } ?: 0
        state.value =
            ModelStatus(ready, message = error, bytes = bytes, total = list.sumOf { it.length })
    }

    protected fun changeConfig(block: () -> Unit) {
        if (!gate.tryLock()) return
        try {
            releaseSession()
            block()
            refresh()
        } finally {
            gate.unlock()
        }
    }

    private fun valid(f: File, a: Artifact): Boolean {
        if (f.length() != a.length) return false
        val digest = MessageDigest.getInstance("SHA-256")
        f.inputStream().buffered().use { input ->
            val buf = ByteArray(128 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) } == a.sha
    }

    private var verified = false

    protected fun verify() {
        if (verified) return
        for (a in assets) {
            if (!valid(File(dir, a.name), a)) {
                state.value = state.value.copy(ready = false, message = "文件缺失或校验失败，请重新下载")
                error("请在设置中修复 " + kind.title)
            }
        }
        verified = true
    }

    protected fun invalidateFiles() {
        verified = false
    }

    override fun cancelDownload() {
        cancelled = true
        call?.cancel()
    }

    override suspend fun deleteModel() =
        withContext(Dispatchers.IO) {
            cancelDownload()
            gate.withLock {
                releaseSession()
                verified = false
                refresh(if (!dir.exists() || dir.deleteRecursively()) "" else "清理未完成")
            }
        }

    override suspend fun downloadModel() =
        withContext(Dispatchers.IO) {
            if (!gate.tryLock()) return@withContext
            cancelled = false
            verified = false
            val total = assets.sumOf { it.length }
            state.value = state.value.copy(busy = true, message = "准备下载")
            try {
                dir.mkdirs()
                var done = 0L
                for (a in assets) {
                    ensureActive()
                    if (cancelled) break
                    val f = File(dir, a.name)
                    if (!valid(f, a)) {
                        val tmp = File(dir, a.name + ".part")
                        var failure: Exception? = null
                        for (host in listOf("hf-mirror.com", "huggingface.co")) {
                            if (cancelled) break
                            try {
                                if (tmp.length() >= a.length && !valid(tmp, a)) check(tmp.delete())
                                if (tmp.length() < a.length) fetch(host, a, tmp, done, total)
                                if (cancelled) break
                                check(tmp.length() == a.length) { "下载中断，可续传" }
                                if (!valid(tmp, a)) {
                                    tmp.delete()
                                    error("SHA-256 不匹配")
                                }
                                android.system.Os.rename(tmp.path, f.path)
                                failure = null
                                break
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                failure = e
                            }
                        }
                        if (!cancelled && failure != null) throw failure
                    }
                    done += a.length
                }
                verified = false
                refresh(if (cancelled) "已暂停，可继续下载" else "")
            } catch (e: CancellationException) {
                refresh()
                throw e
            } catch (e: Exception) {
                refresh(if (cancelled) "已暂停，可继续下载" else "下载失败，可重试 · " + e.javaClass.simpleName)
            } finally {
                call = null
                gate.unlock()
            }
        }

    private suspend fun fetch(host: String, a: Artifact, tmp: File, done: Long, total: Long) {
        var url = Request.Builder().url("https://" + host + "/" + a.uri).build().url
        val start = tmp.length()
        repeat(8) {
            currentCoroutineContext().ensureActive()
            if (cancelled) return
            require(url.isHttps && url.port == 443 && LocalFormulaOcrEngine.isAllowedHost(url.host))
            val req = Request.Builder().url(url).header("Accept-Encoding", "identity")
            if (start > 0) req.header("Range", "bytes=$start-")
            val active = client.newCall(req.build())
            call = active
            if (cancelled) return
            active.execute().use { res ->
                if (res.isRedirect) {
                    url = requireNotNull(url.resolve(res.header("Location").orEmpty()))
                    return@repeat
                }
                check(res.code == 200 || res.code == 206)
                val append = res.code == 206
                if (append)
                    require(res.header("Content-Range")?.startsWith("bytes $start-") == true)
                var count = if (append) start else 0L
                val input = requireNotNull(res.body).byteStream()
                FileOutputStream(tmp, append).use { out ->
                    val buf = ByteArray(128 * 1024)
                    while (!cancelled) {
                        currentCoroutineContext().ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        count += n
                        require(count <= a.length)
                        out.write(buf, 0, n)
                        val pct = ((done + count) * 100 / total).toInt()
                        if (pct != state.value.percent)
                            state.value = state.value.copy(percent = pct, message = "下载中 $pct%")
                    }
                    out.fd.sync()
                }
                return
            }
        }
        error("下载重定向次数超限")
    }
}

class OfflineOcrRouter(context: Context) {
    private val app = context.applicationContext
    private val settings = SettingsRepository(app).general
    private val legacy = File(app.filesDir, "models/pix2text-mfr-onnx")
    val legacyExists = MutableStateFlow(legacy.exists())
    private val pix = Pix2Text15OcrEngine(app)
    internal val vl = PaddleVlOcrEngine(app)
    val engines: List<OfflineOcrEngine> = listOf(pix, vl)

    private companion object {
        // Activity recreation must not leave two independent native model pools.
        val lock = Mutex()
        var resident: OfflineOcrEngine? = null
    }

    private fun releaseOwned() {
        val active = resident ?: return
        if (active in engines) {
            active.releaseSession()
            resident = null
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var idle: Job? = null
    @Volatile private var closed = false
    val preferred =
        MutableStateFlow(
            if (settings.getString("offline_ocr_kind", "") == vl.kind.name) vl.kind else pix.kind
        )
    val task =
        MutableStateFlow(
            OcrTaskMode.entries.firstOrNull { it.name == settings.getString("offline_task", "") }
                ?: OcrTaskMode.FORMULA
        )

    fun selectTask(mode: OcrTaskMode) {
        task.value = mode
        settings.edit().putString("offline_task", mode.name).apply()
    }

    var last: Bitmap? = null
        private set

    var lastKind: OfflineOcrKind? = null
        private set

    var lastMode = OcrTaskMode.FORMULA
        private set

    var assistantDraft by androidx.compose.runtime.mutableStateOf<String?>(null)
    var autoStart = false
    private var penInput = false

    fun choose(kind: OfflineOcrKind) {
        preferred.value = kind
        settings.edit().putString("offline_ocr_kind", kind.name).apply()
    }

    fun target(mode: OcrTaskMode): OfflineOcrKind {
        if (mode != OcrTaskMode.FORMULA) return vl.kind
        return engines.singleOrNull { it.status.value.ready }?.kind ?: preferred.value
    }

    fun rememberInput(bitmap: Bitmap, ink: Boolean = false) {
        penInput = ink
        last = InkRasterizer.fit(bitmap, 1280)
        lastKind = null
        lastMode = task.value
    }

    fun clearInput() {
        autoStart = false
        last = null
        lastKind = null
        lastMode = OcrTaskMode.FORMULA
    }

    suspend fun retry(mode: OcrTaskMode, kind: OfflineOcrKind = target(mode)): String {
        val handwritten = penInput
        val source = requireNotNull(last) { "请重新框选" }
        val engine = engines.first { it.kind == kind }
        require(mode == OcrTaskMode.FORMULA || engine === vl) { "整题和表格需要 PaddleOCR-VL" }
        val answer =
            withContext(Dispatchers.Default) {
                lock.withLock {
                    check(!closed)
                    check(engine.status.value.ready && !engine.status.value.busy) {
                        "请先下载 " + kind.title
                    }
                    idle?.cancel()
                    if (resident !== engine) {
                        resident?.releaseSession()
                        resident = engine
                    }
                    val image =
                        when {
                            engine === pix && handwritten -> InkRasterizer.forEncoder(source)
                            mode == OcrTaskMode.FORMULA -> InkRasterizer.fit(source, 768)
                            else -> source
                        }
                    try {
                        engine.recognize(image, mode)
                    } catch (e: LinkageError) {
                        engine.releaseSession()
                        throw IllegalStateException("此设备无法加载离线引擎", e)
                    } catch (e: Exception) {
                        engine.releaseSession()
                        throw e
                    } finally {
                        if (image !== source) image.recycle()
                        idle =
                            scope.launch {
                                delay(90000)
                                lock.withLock { releaseOwned() }
                            }
                    }
                }
            }
        check(last === source) { "选区已更新" }
        lastKind = kind
        lastMode = mode
        return answer
    }

    fun manage(engine: OfflineOcrEngine, delete: Boolean = false) {
        if (delete) engine.cancelDownload()
        scope.launch {
            if (delete) lock.withLock { engine.deleteModel() }
            else if (!engine.status.value.ready) engine.downloadModel()
        }
    }

    fun quality(q8: Boolean) {
        scope.launch { lock.withLock { vl.setQuality(q8) } }
    }

    fun removeLegacy() {
        scope.launch {
            legacy.deleteRecursively()
            legacyExists.value = legacy.exists()
        }
    }

    fun trim() {
        scope.launch {
            lock.withLock {
                idle?.cancel()
                releaseOwned()
            }
        }
    }

    fun close() {
        closed = true
        engines.forEach { it.cancelDownload() }
        clearInput()
        scope.launch {
            lock.withLock { releaseOwned() }
            scope.cancel()
        }
    }
}
