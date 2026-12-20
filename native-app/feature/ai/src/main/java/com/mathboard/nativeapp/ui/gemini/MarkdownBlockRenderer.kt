package com.mathboard.nativeapp.ui.gemini

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.math.LiveLatexPreviewView

/**
 * Stage 2 & 3: Block-Level Markdown + KaTeX Display Math Parser & Fade-in-per-chunk Renderer.
 */
sealed class MarkdownBlock(val key: String) {
    class Heading(key: String, val level: Int, val text: String) : MarkdownBlock(key)
    class Paragraph(key: String, val text: String) : MarkdownBlock(key)
    class BulletList(key: String, val items: List<String>) : MarkdownBlock(key)
    class Quote(key: String, val text: String) : MarkdownBlock(key)
    class CodeBlock(key: String, val lang: String, val code: String) : MarkdownBlock(key)
    class MathBlock(key: String, val latex: String) : MarkdownBlock(key)
}

object MarkdownBlockParser {
    fun parse(raw: String): List<MarkdownBlock> {
        if (raw.isBlank()) return emptyList()
        val lines = raw.replace("\r\n", "\n").split("\n")
        val blocks = mutableListOf<MarkdownBlock>()
        var i = 0
        var blockIdx = 0

        while (i < lines.size) {
            val line = lines[i]
            val trimmed = line.trim()
            if (trimmed.isEmpty()) {
                i++
                continue
            }

            // 1. Display Math Block $$ ... $$
            if (trimmed.startsWith("$$")) {
                val sb = StringBuilder()
                val afterOpen = trimmed.removePrefix("$$").trim()
                if (afterOpen.endsWith("$$") && afterOpen.length > 2) {
                    sb.append(afterOpen.removeSuffix("$$").trim())
                    i++
                } else {
                    if (afterOpen.isNotEmpty()) sb.append(afterOpen).append("\n")
                    i++
                    while (i < lines.size) {
                        val l = lines[i].trim()
                        if (l.endsWith("$$")) {
                            val beforeClose = l.removeSuffix("$$").trim()
                            if (beforeClose.isNotEmpty()) sb.append(beforeClose)
                            i++
                            break
                        }
                        sb.append(l).append("\n")
                        i++
                    }
                }
                val latex = sb.toString().trim()
                if (latex.isNotEmpty()) {
                    blocks.add(MarkdownBlock.MathBlock("m_$blockIdx", latex))
                    blockIdx++
                }
                continue
            }

            // 2. Fenced Code Block ```lang ... ```
            if (trimmed.startsWith("```")) {
                val lang = trimmed.removePrefix("```").trim()
                val sb = StringBuilder()
                i++
                while (i < lines.size) {
                    if (lines[i].trim().startsWith("```")) {
                        i++
                        break
                    }
                    sb.append(lines[i]).append("\n")
                    i++
                }
                blocks.add(MarkdownBlock.CodeBlock("c_$blockIdx", lang.ifEmpty { "code" }, sb.toString().trimEnd()))
                blockIdx++
                continue
            }

            // 3. Heading #, ##, ###
            if (trimmed.startsWith("#")) {
                val level = trimmed.takeWhile { it == '#' }.length.coerceIn(1, 3)
                val content = trimmed.drop(level).trim()
                if (content.isNotEmpty()) {
                    blocks.add(MarkdownBlock.Heading("h_$blockIdx", level, content))
                    blockIdx++
                }
                i++
                continue
            }

            // 4. Blockquote >
            if (trimmed.startsWith(">")) {
                val sb = StringBuilder()
                while (i < lines.size && lines[i].trim().startsWith(">")) {
                    if (sb.isNotEmpty()) sb.append("\n")
                    sb.append(lines[i].trim().removePrefix(">").trim())
                    i++
                }
                blocks.add(MarkdownBlock.Quote("q_$blockIdx", sb.toString()))
                blockIdx++
                continue
            }

            // 5. Bullet / Numbered List
            if (trimmed.startsWith("- ") || trimmed.startsWith("* ") || Regex("^\\d+\\.\\s+").containsMatchIn(trimmed)) {
                val items = mutableListOf<String>()
                while (i < lines.size) {
                    val t = lines[i].trim()
                    when {
                        t.startsWith("- ") || t.startsWith("* ") -> items.add(t.drop(2).trim())
                        Regex("^\\d+\\.\\s+").containsMatchIn(t) -> items.add(t.replaceFirst(Regex("^\\d+\\.\\s+"), "").trim())
                        else -> break
                    }
                    i++
                }
                blocks.add(MarkdownBlock.BulletList("l_$blockIdx", items))
                blockIdx++
                continue
            }

            // 6. Regular Paragraph (collect until blank line or block boundary)
            val sb = StringBuilder()
            while (i < lines.size) {
                val t = lines[i].trim()
                if (t.isEmpty() || t.startsWith("#") || t.startsWith("```") || t.startsWith("$$") || t.startsWith(">") || t.startsWith("- ") || t.startsWith("* ")) {
                    break
                }
                if (sb.isNotEmpty()) sb.append(" ")
                sb.append(t)
                i++
            }
            if (sb.isNotEmpty()) {
                blocks.add(MarkdownBlock.Paragraph("p_$blockIdx", sb.toString()))
                blockIdx++
            }
        }
        return blocks
    }
}

@Composable
fun MarkdownBlocksView(
    markdown: String,
    onInsertFormulaToCanvas: (String) -> Unit,
    onSendFormulaToGeoGebra: (String) -> Unit
) {
    val blocks = remember(markdown) { MarkdownBlockParser.parse(markdown) }
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        blocks.forEach { block ->
            FadeInChunkWrapper(blockKey = block.key) {
                when (block) {
                    is MarkdownBlock.Heading -> HeadingBlockView(block)
                    is MarkdownBlock.Paragraph -> ParagraphBlockView(block.text)
                    is MarkdownBlock.BulletList -> BulletListBlockView(block.items)
                    is MarkdownBlock.Quote -> QuoteBlockView(block.text)
                    is MarkdownBlock.CodeBlock -> CodeBlockView(block)
                    is MarkdownBlock.MathBlock -> MathFormulaBlockCard(
                        latex = block.latex,
                        onInsertCanvas = { onInsertFormulaToCanvas(block.latex) },
                        onSendGeoGebra = { onSendFormulaToGeoGebra(block.latex) }
                    )
                }
            }
        }
    }
}

/**
 * Stage 3: Smooth Fade-In + Subtle 6dp Rise per newly streamed block.
 */
@Composable
private fun FadeInChunkWrapper(blockKey: String, content: @Composable () -> Unit) {
    val alpha = remember(blockKey) { Animatable(0f) }
    val offsetY = remember(blockKey) { Animatable(12f) }
    LaunchedEffect(blockKey) {
        alpha.animateTo(1f, animationSpec = tween(240, easing = FastOutSlowInEasing))
    }
    LaunchedEffect(blockKey) {
        offsetY.animateTo(0f, animationSpec = tween(240, easing = FastOutSlowInEasing))
    }
    Box(
        modifier = Modifier.graphicsLayer {
            this.alpha = alpha.value
            translationY = offsetY.value
        }
    ) {
        content()
    }
}

@Composable
private fun HeadingBlockView(block: MarkdownBlock.Heading) {
    val size = when (block.level) {
        1 -> 19.sp
        2 -> 17.sp
        else -> 15.5.sp
    }
    Text(
        text = parseInlineStyles(block.text),
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = size,
        fontWeight = FontWeight.SemiBold,
        lineHeight = (size.value + 6f).sp,
        modifier = Modifier.padding(top = 4.dp)
    )
}

@Composable
private fun ParagraphBlockView(text: String) {
    Text(
        text = parseInlineStyles(text),
        color = MaterialTheme.colorScheme.onSurface,
        fontSize = 15.sp,
        lineHeight = 23.sp
    )
}

@Composable
private fun BulletListBlockView(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items.forEach { item ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "•",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(end = 8.dp)
                )
                Text(
                    text = parseInlineStyles(item),
                    color = MaterialTheme.colorScheme.onSurface,
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun QuoteBlockView(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(36.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.primary)
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = parseInlineStyles(text),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 13.5.sp,
            lineHeight = 20.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun CodeBlockView(block: MarkdownBlock.CodeBlock) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer)
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = block.lang,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Medium
                )
                TextButton(onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("code", block.code))
                    Toast.makeText(context, "已复制代码", Toast.LENGTH_SHORT).show()
                }) {
                    Text("复制", fontSize = 12.sp)
                }
            }
            Text(
                text = block.code,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(12.dp)
            )
        }
    }
}

@Composable
private fun MathFormulaBlockCard(
    latex: String,
    onInsertCanvas: () -> Unit,
    onSendGeoGebra: () -> Unit
) {
    val inkColor = MaterialTheme.colorScheme.onSurface.toArgb()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            AndroidView(
                factory = { ctx ->
                    LiveLatexPreviewView(ctx).apply {
                        textColor = inkColor
                        this.latex = latex
                    }
                },
                update = { view ->
                    view.textColor = inkColor
                    view.latex = latex
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onSendGeoGebra) {
                    Text("发到 GeoGebra", fontSize = 12.sp)
                }
                TextButton(onClick = onInsertCanvas) {
                    Text("插入画布", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun parseInlineStyles(text: String): AnnotatedString {
    val codeBg = MaterialTheme.colorScheme.surfaceContainerHigh
    val primaryColor = MaterialTheme.colorScheme.primary
    return buildAnnotatedString {
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("**", i) -> {
                    val end = text.indexOf("**", i + 2)
                    if (end > i + 2) {
                        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) {
                            append(text.substring(i + 2, end))
                        }
                        i = end + 2
                    } else {
                        append('*'); i++
                    }
                }
                text[i] == '`' -> {
                    val end = text.indexOf('`', i + 1)
                    if (end > i + 1) {
                        withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = codeBg, color = primaryColor, fontSize = 13.5.sp)) {
                            append(" ${text.substring(i + 1, end)} ")
                        }
                        i = end + 1
                    } else {
                        append('`'); i++
                    }
                }
                text[i] == '*' -> {
                    val end = text.indexOf('*', i + 1)
                    if (end > i + 1) {
                        withStyle(SpanStyle(fontStyle = FontStyle.Italic)) {
                            append(text.substring(i + 1, end))
                        }
                        i = end + 1
                    } else {
                        append('*'); i++
                    }
                }
                else -> {
                    append(text[i]); i++
                }
            }
        }
    }
}
