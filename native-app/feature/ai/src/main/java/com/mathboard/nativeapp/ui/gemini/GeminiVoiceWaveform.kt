package com.mathboard.nativeapp.ui.gemini

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Stage 4: Real AudioRecord PCM 16kHz live amplitude sampler with graceful demo fallback
 * when RECORD_AUDIO permission is not yet granted.
 */
class LiveAudioWaveformSampler(private val context: Context, private val barCount: Int = 28) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val _bars = MutableStateFlow(FloatArray(barCount) { 0.12f })
    val bars: StateFlow<FloatArray> = _bars

    private val _usingRealMic = MutableStateFlow(false)
    val usingRealMic: StateFlow<Boolean> = _usingRealMic

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun start() {
        stop()
        job = scope.launch {
            if (hasMicPermission()) {
                val sampleRate = 16000
                val minBuf = AudioRecord.getMinBufferSize(
                    sampleRate,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT
                ).coerceAtLeast(2048)

                val recorder = runCatching {
                    AudioRecord(
                        MediaRecorder.AudioSource.MIC,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf
                    )
                }.getOrNull()

                if (recorder != null && recorder.state == AudioRecord.STATE_INITIALIZED) {
                    _usingRealMic.value = true
                    val buffer = ShortArray(1024)
                    val ring = FloatArray(barCount) { 0.12f }
                    try {
                        recorder.startRecording()
                        while (isActive) {
                            val read = recorder.read(buffer, 0, buffer.size)
                            if (read > 0) {
                                var sumSq = 0.0
                                for (i in 0 until read) {
                                    val s = buffer[i].toDouble() / 32768.0
                                    sumSq += s * s
                                }
                                val rms = sqrt(sumSq / read).toFloat()
                                val norm = (rms * 5.5f).coerceIn(0.10f, 1.0f)
                                System.arraycopy(ring, 1, ring, 0, barCount - 1)
                                ring[barCount - 1] = norm
                                _bars.value = ring.copyOf()
                            }
                            delay(24L)
                        }
                    } finally {
                        runCatching { recorder.stop() }
                        runCatching { recorder.release() }
                    }
                    return@launch
                }
            }

            // Graceful animated fallback waveform when mic permission is not yet granted
            _usingRealMic.value = false
            var phase = 0f
            while (isActive) {
                phase += 0.22f
                val arr = FloatArray(barCount) { idx ->
                    val centerWeight = 1f - abs(idx - barCount / 2f) / (barCount / 2f)
                    val wave = 0.25f + 0.55f * abs(sin(phase + idx * 0.42f))
                    (0.12f + wave * centerWeight).coerceIn(0.12f, 0.95f)
                }
                _bars.value = arr
                delay(32L)
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    fun release() {
        stop()
        scope.cancel()
    }
}

@Composable
fun GeminiVoiceWaveformSheetContent(
    onRequestMicPermission: () -> Unit,
    onSubmitQuickVoicePrompt: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val sampler = remember { LiveAudioWaveformSampler(context) }
    val bars by sampler.bars.collectAsState()
    val usingRealMic by sampler.usingRealMic.collectAsState()

    LaunchedEffect(Unit) { sampler.start() }
    DisposableEffect(Unit) { onDispose { sampler.release() } }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GeminiSparkleIcon(size = 24.dp, spinning = true)
            Text(
                text = if (usingRealMic) "正在聆听（AudioRecord 实时波形）" else "语音波形预览（点击授权麦克风）",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Spacer(Modifier.height(20.dp))

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(84.dp)
        ) {
            val count = bars.size
            val gap = 6.dp.toPx()
            val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(4.dp.toPx())
            val brush = Brush.horizontalGradient(
                colors = listOf(
                    Color(0xFF4285F4),
                    Color(0xFF9B72CB),
                    Color(0xFFD96570),
                    Color(0xFF1ABCE0)
                )
            )
            val cy = size.height / 2f
            for (i in 0 until count) {
                val h = (bars[i] * size.height * 0.88f).coerceAtLeast(8.dp.toPx())
                val x = i * (barW + gap)
                drawRoundRect(
                    brush = brush,
                    topLeft = Offset(x, cy - h / 2f),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
        ) {
            if (!usingRealMic) {
                FilledTonalButton(onClick = {
                    onRequestMicPermission()
                    sampler.start()
                }) {
                    Text("授权麦克风", fontSize = 13.sp)
                }
            }
            FilledTonalButton(onClick = {
                onSubmitQuickVoicePrompt("请帮我分析当前画布上的数学推导，并给出关键步骤与公式。")
            }) {
                Text("语音转提问：解析当前页", fontSize = 13.sp)
            }
            Button(onClick = onDismiss) {
                Text("完成", fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}
