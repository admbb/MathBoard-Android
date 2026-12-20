package com.mathboard.nativeapp.network

import android.content.Context
import android.graphics.Bitmap
import com.mathboard.nativeapp.storage.SettingsRepository
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow

internal class PaddleVlOcrEngine(context: Context) :
    ManagedOcr(context, OfflineOcrKind.PADDLE_VL_09B, "paddleocr-vl-0.9b") {
    private val prefs = SettingsRepository(context).general
    val q8 = MutableStateFlow(prefs.getBoolean("vl_quality_q8", false))
    private val common =
        listOf(
            Artifact(
                "chat_template.jinja",
                "PaddlePaddle/PaddleOCR-VL-1.5-GGUF/resolve/cc977c16989848c264d813ec1705cb181b7a21ee/chat_template.jinja",
                1831L,
                "1369e43952c7a84e834be95732d65111e96cbefe30aa32a4826eca344f5ef939",
            ),
            Artifact(
                "mmproj-f16.gguf",
                "noctrex/PaddleOCR-VL-1.5-GGUF/resolve/2ed8e92351aedf731f6ad08fa9022b1e14297a55/mmproj-F16.gguf",
                880415744L,
                "68cf6bc6c4c54e3c177a080b37fdffe80b1193ae82c813fa1750d5172c311fca",
            ),
        )
    private val weights =
        listOf(
            Artifact(
                "q4.gguf",
                "dragoon49/PaddleOCR-VL-1.5-Q_4_K_M-GGUF/resolve/21621af87ac4cb102e8a04a824d960e19a230fdf/PaddleOCR-VL-1.5.gguf",
                300219296L,
                "32f970940432b5009f225d6d9b1d9298dba35aa98c7f427cbb30abf54aafc2a5",
            ),
            Artifact(
                "q8.gguf",
                "noctrex/PaddleOCR-VL-1.5-GGUF/resolve/2ed8e92351aedf731f6ad08fa9022b1e14297a55/PaddleOCR-VL-1.5-Q8_0.gguf",
                498316224L,
                "05e38cf42a239af34885439ab4df2ce94807997b773ff3f31b764b1d7f305b0a",
            ),
        )
    override val assets
        get() = common + weights[if (q8.value) 1 else 0]

    private var handle = 0L

    init {
        refresh()
    }

    fun setQuality(high: Boolean) = changeConfig {
        invalidateFiles()
        q8.value = high
        prefs.edit().putBoolean("vl_quality_q8", high).apply()
    }

    private external fun load(file: String, projector: String): Long

    private external fun infer(id: Long, w: Int, h: Int, rgb: ByteArray, prompt: String): ByteArray

    private external fun unload(id: Long)

    override fun releaseSession() {
        if (handle != 0L) {
            unload(handle)
            handle = 0
        }
    }

    // Specialize the pinned single-user Jinja template. mtmd adds IMAGE_START/END.
    private fun prompt(mode: OcrTaskMode): String {
        val template = File(dir, "chat_template.jinja").readText()
        fun literal(value: String): String {
            require(template.contains("\"$value\"")) { "不兼容的对话模板" }
            return value.replace("\\n", "\n")
        }
        literal("<|IMAGE_START|><|IMAGE_PLACEHOLDER|><|IMAGE_END|>")
        val task =
            when (mode) {
                OcrTaskMode.FORMULA -> "Formula Recognition:"
                OcrTaskMode.MIXED_PROBLEM -> "OCR:"
                OcrTaskMode.TABLE -> "Table Recognition:"
            }
        return literal("<|begin_of_sentence|>") +
            literal("User: ") +
            "<image>" +
            task +
            literal("\\n") +
            literal("Assistant:\\n")
    }

    override suspend fun recognize(bitmap: Bitmap, mode: OcrTaskMode): String {
        if (handle == 0L) {
            verify()
            // This bundled ggml CPU backend is built for ARMv8.2 + fp16/dotprod/i8mm.
            val features =
                File("/proc/cpuinfo").useLines { lines ->
                    lines
                        .filter { it.startsWith("Features") }
                        .map { it.substringAfter(':').trim().split(' ').toSet() }
                        .toList()
                }
            check(
                features.isNotEmpty() &&
                    features.all { it.containsAll(listOf("asimdhp", "asimddp", "i8mm")) }
            ) {
                "此处理器不支持 PaddleOCR-VL 加速指令，请选用 Pix2Text"
            }
            System.loadLibrary("mathboard_vl")
            handle = load(File(dir, assets.last().name).path, File(dir, common[1].name).path)
        }
        val w = bitmap.width
        val h = bitmap.height
        val rgb = ByteArray(w * h * 3)
        val line = IntArray(w)
        var index = 0
        for (y in 0 until h) {
            bitmap.getPixels(line, 0, w, 0, y, w, 1)
            for (c in line) {
                rgb[index++] = (c ushr 16).toByte()
                rgb[index++] = (c ushr 8).toByte()
                rgb[index++] = c.toByte()
            }
        }
        val text =
            infer(handle, w, h, rgb, prompt(mode)).toString(Charsets.UTF_8).trim().ifBlank {
                error("未识别到内容，请重新框选")
            }
        return when (mode) {
            OcrTaskMode.FORMULA ->
                LocalFormulaOcrEngine.cleanDecodedLatex(text.removeSurrounding("\\[", "\\]"))
            OcrTaskMode.MIXED_PROBLEM ->
                text
                    .replace("\\(", "$")
                    .replace("\\)", "$")
                    .replace("\\[", "$$")
                    .replace("\\]", "$$")
            OcrTaskMode.TABLE -> markdownTable(text)
        }
    }
}

internal fun markdownTable(text: String): String {
    val rows =
        when {
            "<fcel>" in text ->
                text.split("<nl>").map { row ->
                    row.split(Regex("<(?:fcel|ecel|lcel|ucel|xcel)>")).drop(1)
                }
            "<tr" in text ->
                Regex("(?is)<tr[^>]*>(.*?)</tr>")
                    .findAll(text)
                    .map { row ->
                        Regex("(?is)<t[dh][^>]*>(.*?)</t[dh]>")
                            .findAll(row.groupValues[1])
                            .map { it.groupValues[1] }
                            .toList()
                    }
                    .toList()
            else ->
                text
                    .lines()
                    .filterNot { it.matches(Regex("[| :\\-]+")) }
                    .map { it.trim().trim('|').split('|', '\t') }
        }.filter { it.isNotEmpty() }
    val width = rows.maxOfOrNull { it.size } ?: error("未找到表格")
    require(width <= 200)
    fun line(cells: List<String>) =
        (0 until width).joinToString(" | ", "| ", " |") {
            cells.getOrNull(it).orEmpty().trim().replace("|", "\\|").replace("\n", "<br>")
        }
    return (listOf(line(rows.first()), line(List(width) { "---" })) + rows.drop(1).map(::line))
        .joinToString("\n")
}
