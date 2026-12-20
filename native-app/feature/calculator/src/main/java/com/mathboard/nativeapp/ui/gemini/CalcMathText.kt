package com.mathboard.nativeapp.ui.gemini

import android.graphics.Paint
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.math.*

@Composable
internal fun CalcMathText(
    tex: String,
    modifier: Modifier = Modifier,
    sp: Int = 19,
    tint: Color = LocalContentColor.current,
    scroll: Boolean = false,
    right: Boolean = false,
) {
    val ctx = LocalContext.current
    val fontPx = with(LocalDensity.current) { sp.sp.toPx() }
    val paint =
        remember(fontPx, tint, ctx) {
            NativeMathRenderer.initFonts(ctx)
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = tint.toArgb()
                textSize = fontPx
            }
        }
    val box =
        remember(tex, paint) {
            val safe = tex.take(2048)
            val src =
                if (safe.count { it == '{' || it == '^' || it == '_' } > 120) "表达式过长" else safe
            NativeMathRenderer.prepareLine(src, fontPx, paint)
        }
    val state = rememberScrollState()
    LaunchedEffect(tex, state.maxValue) { if (scroll) state.scrollTo(state.maxValue) }
    Box(
        modifier
            .semantics { contentDescription = tex }
            .then(if (scroll) Modifier.horizontalScroll(state) else Modifier)
    ) {
        Canvas(
            if (scroll)
                Modifier.width(with(LocalDensity.current) { (box.width + 4).toDp() })
                    .fillMaxHeight()
            else Modifier.fillMaxSize()
        ) {
            val h = box.ascent + box.descent
            val scale =
                minOf(
                    1f,
                    size.width / box.width.coerceAtLeast(1f),
                    size.height / h.coerceAtLeast(1f),
                )
            val c = drawContext.canvas.nativeCanvas
            c.save()
            c.translate(
                if (right) size.width - scale * box.width else 0f,
                (size.height - scale * h) / 2,
            )
            c.scale(scale, scale)
            box.draw(c, 0f, box.ascent, paint)
            c.restore()
        }
    }
}
