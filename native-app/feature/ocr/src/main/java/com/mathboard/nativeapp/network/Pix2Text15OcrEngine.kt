package com.mathboard.nativeapp.network

import ai.onnxruntime.*
import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.nio.FloatBuffer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal class Pix2Text15OcrEngine(context: Context) :
    ManagedOcr(context, OfflineOcrKind.PIX2TEXT_15, "pix2text-mfr-1.5") {
    override val assets =
        listOf(
            Artifact(
                "encoder_model.onnx",
                "strangelab/pix2text-mfr-1.5-onnx-cache/resolve/7b65184e1789147506b8e18e1ccad7ccaaed7cc3/encoder_model.onnx",
                87510770L,
                "080a3f660f08bc9ebcacdd96e34be6b6400f8c7e62d7cd0dd8251badc37f610b",
            ),
            Artifact(
                "decoder_model_merged.onnx",
                "strangelab/pix2text-mfr-1.5-onnx-cache/resolve/7b65184e1789147506b8e18e1ccad7ccaaed7cc3/decoder_model_merged.onnx",
                32196694L,
                "bdaca28c930e12a3d1149cac5327047fc3e63f32ea62c3cd88f578b74199662f",
            ),
            Artifact(
                "tokenizer.json",
                "strangelab/pix2text-mfr-1.5-onnx-cache/resolve/7b65184e1789147506b8e18e1ccad7ccaaed7cc3/tokenizer.json",
                113168L,
                "4ffbeb2143e6a38324bb6111b7a8109530d38a076a8439aa5777535f0a32758a",
            ),
        )
    private var encoder: OrtSession? = null
    private var decoder: OrtSession? = null
    private var vocabulary = emptyMap<Int, String>()

    init {
        refresh()
    }

    private fun load(env: OrtEnvironment) {
        if (encoder != null && decoder != null) return
        verify()
        val vocab =
            JSONObject(File(dir, "tokenizer.json").readText())
                .getJSONObject("model")
                .getJSONObject("vocab")
        vocabulary = vocab.keys().asSequence().associateBy { vocab.getInt(it) }
        OrtSession.SessionOptions().use { opts ->
            opts.setIntraOpNumThreads(4)
            opts.setInterOpNumThreads(1)
            opts.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
            encoder = env.createSession(File(dir, assets[0].name).path, opts)
            decoder = env.createSession(File(dir, assets[1].name).path, opts)
        }
    }

    override fun releaseSession() {
        decoder?.close()
        decoder = null
        encoder?.close()
        encoder = null
        vocabulary = emptyMap()
    }

    override suspend fun recognize(bitmap: Bitmap, mode: OcrTaskMode): String {
        require(mode == OcrTaskMode.FORMULA)
        val env = OrtEnvironment.getEnvironment()
        load(env)
        val resized = Bitmap.createScaledBitmap(bitmap, 384, 384, true)
        val pixels = IntArray(384 * 384)
        resized.getPixels(pixels, 0, 384, 0, 0, 384, 384)
        if (resized !== bitmap) resized.recycle()
        val buffer = FloatArray(pixels.size * 3)
        for (i in pixels.indices) for (c in 0..2) buffer[c * pixels.size + i] =
            ((pixels[i] ushr (16 - c * 8)) and 255) / 127.5f - 1
        return OnnxTensor.createTensor(env, FloatBuffer.wrap(buffer), longArrayOf(1, 3, 384, 384))
            .use { image ->
                encoder!!.run(mapOf("pixel_values" to image)).use { encoded ->
                    OnnxTensor.createTensor(env, FloatBuffer.allocate(0), longArrayOf(1, 8, 0, 32))
                        .use { empty -> decode(env, encoded[0] as OnnxTensor, empty) }
                }
            }
    }

    // The merged decoder emits cross-attention tensors only on its first pass.
    // Keep that result alive until EOS, rotating only the self-attention cache.
    private suspend fun decode(env: OrtEnvironment, hidden: OnnxTensor, empty: OnnxTensor): String {
        val session = decoder!!
        val names = session.inputNames.filter { it.startsWith("past_key_values.") }
        require(names.size == 24)
        var first: OrtSession.Result? = null
        var previous: OrtSession.Result? = null
        val ids = mutableListOf<Long>()
        var token = 1L
        try {
            repeat(512) {
                currentCoroutineContext().ensureActive()
                val feed = mutableMapOf("encoder_hidden_states" to hidden)
                for (name in names) {
                    val owner = if (".encoder." in name) first else previous
                    feed[name] =
                        if (owner == null) empty
                        else
                            owner.get(name.replaceFirst("past_key_values.", "present.")).get()
                                as OnnxTensor
                }
                val result =
                    OnnxTensor.createTensor(env, arrayOf(longArrayOf(token))).use { id ->
                        OnnxTensor.createTensor(env, booleanArrayOf(first != null)).use { branch ->
                            feed["input_ids"] = id
                            feed["use_cache_branch"] = branch
                            session.run(feed)
                        }
                    }
                if (previous !== first) previous?.close()
                previous = result
                if (first == null) first = result
                val logits = (result.get("logits").get() as OnnxTensor).floatBuffer
                token = (0 until logits.limit()).maxBy { logits[it] }.toLong()
                if (token == 2L) {
                    val text = ids.joinToString("") { vocabulary[it.toInt()].orEmpty() }
                    return LocalFormulaOcrEngine.cleanDecodedLatex(
                            LocalFormulaOcrEngine.byteLevelDecode(text)
                        )
                        .ifBlank { error("未识别到清晰公式，请重新框选") }
                }
                ids.add(token)
                check(!LocalFormulaOcrEngine.hasTrailingRepetitionLoop(ids)) { "识别结果重复，请缩小选区" }
            }
            error("公式过长，请分段识别")
        } finally {
            if (previous !== first) previous?.close()
            first?.close()
        }
    }
}
