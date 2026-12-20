package com.mathboard.nativeapp.ui.gemini

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Stage 3: AGSL Iridescent Gemini Aurora RuntimeShader (Android 13+ / API 33+, natively accelerated
 * on Samsung Galaxy Tab S10 FE+ Exynos 1580 Android 15) with automatic smooth sweepGradient fallback
 * for Android 10-12.
 */
private const val GEMINI_AURORA_AGSL = """
uniform float2 uResolution;
uniform float uTime;
uniform float uIntensity;

half4 main(float2 fragCoord) {
    float2 uv = fragCoord / max(uResolution, float2(1.0));
    float angle = uTime * 1.4 + uv.x * 3.14159 + uv.y * 2.1;
    float w1 = 0.5 + 0.5 * sin(angle);
    float w2 = 0.5 + 0.5 * sin(angle * 1.35 + 2.094);
    float w3 = 0.5 + 0.5 * sin(angle * 0.85 + 4.188);

    // Signature Gemini Aurora Palette: Google Blue -> Iris Violet -> Coral Rose -> Cyan
    float3 cBlue   = float3(0.259, 0.522, 0.957);
    float3 cViolet = float3(0.608, 0.447, 0.796);
    float3 cCoral  = float3(0.851, 0.396, 0.439);
    float3 cCyan   = float3(0.102, 0.737, 0.863);

    float3 col = mix(cBlue, cViolet, w1);
    col = mix(col, cCoral, w2 * 0.55);
    col = mix(col, cCyan, w3 * 0.35);

    return half4(col, uIntensity);
}
"""

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun rememberAgslAuroraBrush(timeSec: Float, intensity: Float): ShaderBrush {
    val shader = remember { RuntimeShader(GEMINI_AURORA_AGSL) }
    return remember(timeSec, intensity) {
        shader.setFloatUniform("uTime", timeSec)
        shader.setFloatUniform("uIntensity", intensity)
        ShaderBrush(shader)
    }
}

@Composable
fun rememberGeminiAuroraTime(speedSeconds: Int = 5): Float {
    val infinite = rememberInfiniteTransition(label = "gemini_aurora")
    val phase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = speedSeconds * 1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "aurora_phase"
    )
    return phase
}

/**
 * Draws an animated AGSL iridescent glow border around a rounded Gemini pill or card.
 */
fun Modifier.geminiAuroraBorder(
    active: Boolean,
    cornerRadius: Dp = 28.dp,
    strokeWidth: Dp = 2.dp
): Modifier = composed {
    if (!active) return@composed this
    val time = rememberGeminiAuroraTime(speedSeconds = 4)
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RuntimeShader(GEMINI_AURORA_AGSL) else null
    }
    drawWithCache {
        val strokePx = strokeWidth.toPx()
        val radiusPx = cornerRadius.toPx()
        val brush: Brush = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null) {
            shader.setFloatUniform("uResolution", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
            shader.setFloatUniform("uTime", time)
            shader.setFloatUniform("uIntensity", 0.95f)
            ShaderBrush(shader)
        } else {
            // Low-API smooth animated gradient fallback
            val dx = cos(time.toDouble()).toFloat() * size.width * 0.5f
            val dy = sin(time.toDouble()).toFloat() * size.height * 0.5f
            Brush.linearGradient(
                colors = listOf(
                    Color(0xFF4285F4),
                    Color(0xFF9B72CB),
                    Color(0xFFD96570),
                    Color(0xFF1ABCE0),
                    Color(0xFF4285F4)
                ),
                start = Offset(size.width * 0.5f - dx, size.height * 0.5f - dy),
                end = Offset(size.width * 0.5f + dx, size.height * 0.5f + dy)
            )
        }
        onDrawWithContent {
            drawContent()
            drawRoundRect(
                brush = if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) brush else Brush.horizontalGradient(listOf(Color(0xff4285f4),Color(0xff9b72cb))),
                cornerRadius = CornerRadius(radiusPx, radiusPx),
                style = Stroke(width = strokePx)
            )
        }
    }
}

/**
 * Animated 4-point Gemini Sparkle Star powered by AGSL Shader (API 33+) / Gradient Fallback.
 */
@Composable
fun GeminiSparkleIcon(
    modifier: Modifier = Modifier,
    size: Dp = 26.dp,
    spinning: Boolean = false
) {
    val time = rememberGeminiAuroraTime(speedSeconds = if (spinning) 2 else 6)
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) RuntimeShader(GEMINI_AURORA_AGSL) else null
    }
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * 0.46f
        val pulse = if (spinning) 0.90f + 0.12f * sin(time * 2.5f) else 1f
        val pr = r * pulse

        val path = Path().apply {
            moveTo(cx, cy - pr)
            quadraticTo(cx, cy, cx + pr, cy)
            quadraticTo(cx, cy, cx, cy + pr)
            quadraticTo(cx, cy, cx - pr, cy)
            quadraticTo(cx, cy, cx, cy - pr)
            close()
        }

        val brush: Brush = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && shader != null &&
            drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
            shader.setFloatUniform("uResolution", w.coerceAtLeast(1f), h.coerceAtLeast(1f))
            shader.setFloatUniform("uTime", time)
            shader.setFloatUniform("uIntensity", 1f)
            ShaderBrush(shader)
        } else {
            Brush.linearGradient(
                colors = listOf(Color(0xFF4285F4), Color(0xFF9B72CB), Color(0xFFD96570))
            )
        }
        drawPath(path = path, brush = brush)
    }
}
