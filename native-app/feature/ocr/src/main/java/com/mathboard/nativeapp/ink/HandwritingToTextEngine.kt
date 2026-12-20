package com.mathboard.nativeapp.ink

import android.content.Context
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.mathboard.nativeapp.model.InkStroke
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * On-device ML Kit Digital Ink Recognition (Chinese + English + Digits, ~18 MB opt-in model).
 * Converts native S Pen InkStrokes directly to clean editable text in < 100ms offline.
 */
class HandwritingToTextEngine(private val context: Context) {

    private val modelIdentifier = DigitalInkRecognitionModelIdentifier.fromLanguageTag("zh-Hani")
        ?: DigitalInkRecognitionModelIdentifier.EN_US
    private val model = DigitalInkRecognitionModel.builder(modelIdentifier).build()
    private val modelManager = RemoteModelManager.getInstance()

    suspend fun isModelDownloaded(): Boolean = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            modelManager.isModelDownloaded(model)
                .addOnSuccessListener { downloaded -> if (cont.isActive) cont.resume(downloaded) }
                .addOnFailureListener { if (cont.isActive) cont.resume(false) }
        }
    }

    suspend fun downloadModel(): Unit = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            val conditions = DownloadConditions.Builder().build()
            modelManager.download(model, conditions)
                .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
        }
    }

    suspend fun deleteModel(): Unit = withContext(Dispatchers.IO) {
        suspendCancellableCoroutine { cont ->
            modelManager.deleteDownloadedModel(model)
                .addOnSuccessListener { if (cont.isActive) cont.resume(Unit) }
                .addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
        }
    }

    suspend fun recognizeStrokes(strokes: List<InkStroke>): String = withContext(Dispatchers.Default) {
        if (strokes.isEmpty()) throw IllegalArgumentException("请先手写或套索选中笔迹")
        if (!isModelDownloaded()) {
            downloadModel()
        }
        val inkBuilder = Ink.builder()
        var t = -1L
        var previousEnd = -1L
        for (stroke in strokes) {
            val points = com.mathboard.nativeapp.canvas.JetpackInkBridge.expand(stroke).points
            if (points.isEmpty()) continue
            val sb = Ink.Stroke.builder()
            val start = points.first().eventTimeMs
            val pause = if (previousEnd >= 0 && start > previousEnd) start - previousEnd else 40L
            val base = if (t < 0) 0L else t + pause
            for ((index, pt) in points.withIndex()) {
                val elapsed = if (start >= 0 && pt.eventTimeMs >= start) pt.eventTimeMs - start else index * 8L
                t = maxOf(t + 1L, base + elapsed)
                sb.addPoint(Ink.Point.create(pt.x, pt.y, t))
            }
            previousEnd = points.last().eventTimeMs
            inkBuilder.addStroke(sb.build())
        }
        val ink = inkBuilder.build()
        val recognizer = DigitalInkRecognition.getClient(
            DigitalInkRecognizerOptions.builder(model).build()
        )
        try {
            suspendCancellableCoroutine { cont ->
                recognizer.recognize(ink)
                    .addOnSuccessListener { result ->
                        val text = result.candidates.firstOrNull()?.text?.trim().orEmpty()
                        if (cont.isActive) cont.resume(text)
                    }
                    .addOnFailureListener { e ->
                        if (cont.isActive) cont.resumeWithException(e)
                    }
            }
        } finally {
            runCatching { recognizer.close() }
        }
    }
}
