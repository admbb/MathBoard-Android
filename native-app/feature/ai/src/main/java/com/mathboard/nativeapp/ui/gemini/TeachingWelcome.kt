package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.mathboard.nativeapp.model.CustomQuickPrompt
import com.mathboard.nativeapp.model.LessonCard
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import com.mathboard.nativeapp.model.TeachingStage
import com.mathboard.nativeapp.network.TutorClient
import kotlinx.coroutines.delay

@Composable
internal fun ServiceStatus(client: TutorClient, provider: String, streaming: Boolean) {
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    val paired = client.isLanConfigured()
    val revision = client.lanRevision()
    var ready by remember(provider, revision) { mutableStateOf<Boolean?>(null) }
    LaunchedEffect(lifecycle, provider, paired, revision, streaming) {
        if (provider != "orca_lan" || !paired || streaming) return@LaunchedEffect
        lifecycle?.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            ready = null
            while (true) {
                ready = client.checkLanReady()
                delay(if (ready == true) 60_000L else 20_000L)
            }
        }
    }
    val colors = MaterialTheme.colorScheme
    val (label, dot) = if (provider == "orca_lan") {
        when {
            !paired -> "局域网未配对" to colors.outline
            streaming -> "局域网请求中" to colors.primary
            ready == true -> "本地服务已就绪" to Color(0xFF169B64)
            ready == false -> "局域网未连接" to colors.error
            else -> "正在连接局域网" to colors.primary
        }
    } else {
        val name = when (provider) {
            "deepseek" -> "DeepSeek"
            "gemini" -> "Gemini"
            else -> "豆包"
        }
        if (client.hasApiKey(provider)) "$name 已配置" to colors.primary else "$name 待配置" to colors.outline
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(Modifier.size(7.dp).background(dot, CircleShape))
        Text(label, fontSize = 11.sp, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun TeachingWelcome(
    stage: TeachingStage,
    onStage: (TeachingStage) -> Unit,
    onCard: (LessonCard) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.widthIn(max = 720.dp).fillMaxSize()) {
        val narrow = maxWidth < 376.dp
        val roomy = maxWidth >= 540.dp
        val cardColor = if (roomy) colors.surfaceContainer else colors.surfaceContainerLowest.copy(alpha = 0.82f)
        val compact = maxHeight < 445.dp
        val short = maxHeight < 385.dp
        val balanced = LocalTextStyle.current.copy(lineBreak = LineBreak.Heading)
        val textWidth = maxWidth.value / LocalDensity.current.fontScale
        val singleColumn = textWidth < 310f
        val gap = if (compact) 10.dp else 18.dp
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = if (narrow) 14.dp else 22.dp)
            .padding(top = if (compact) 6.dp else (maxHeight * 0.075f).coerceAtMost(48.dp), bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GeminiSparkleIcon(size = if (roomy) 32.dp else 26.dp, spinning = false)
                Spacer(Modifier.width(8.dp))
                Text("你好，今天准备讲哪道题？",
                    fontSize = when { roomy -> 29.sp; narrow -> 19.sp; else -> 22.sp },
                    fontWeight = FontWeight.SemiBold,
                    style = TextStyle(brush = Brush.linearGradient(
                        listOf(Color(0xFF377EEB), Color(0xFF9165C7), Color(0xFFD45C73)))))
            }
            Spacer(Modifier.height(7.dp))
            Text(if (textWidth < 415f)
                "支持手写板书识别、清晰公式排版\n与 GeoGebra 动态图形联动。"
                else "支持手写板书识别、清晰公式排版与 GeoGebra 动态图形联动。",
                fontSize = if (roomy) 16.sp else 13.sp, lineHeight = 20.sp, letterSpacing = 0.sp,
                style = balanced, color = colors.onSurfaceVariant)
            Spacer(Modifier.height(gap))
            Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceContainerHigh, CircleShape)
                .padding(4.dp)) {
                for (choice in TeachingStage.entries) {
                    val active = choice == stage
                    Box(Modifier.weight(1f).clip(CircleShape)
                        .background(if (active) colors.primary else Color.Transparent)
                        .selectable(selected = active, role = Role.Tab) { onStage(choice) }
                        .heightIn(min = if (compact) 36.dp else 40.dp),
                        contentAlignment = Alignment.Center) {
                        Text(choice.label, color = if (active) colors.onPrimary else colors.onSurfaceVariant,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium, fontSize = 15.sp)
                    }
                }
            }
            Spacer(Modifier.height(gap))
            val icons = when (stage) {
                TeachingStage.PRIMARY -> listOf(Icons.Rounded.CropFree, Icons.Rounded.Straighten, Icons.Rounded.Category, Icons.Rounded.Calculate)
                TeachingStage.MIDDLE -> listOf(Icons.Rounded.CropFree, Icons.AutoMirrored.Rounded.ShowChart, Icons.Rounded.Architecture, Icons.Rounded.Route)
                TeachingStage.HIGH -> listOf(Icons.Rounded.CropFree, Icons.Rounded.Functions, Icons.Rounded.Gesture, Icons.Rounded.ViewInAr)
            }
            val columns = if (singleColumn) 1 else 2
            stage.cards.chunked(columns).forEachIndexed { row, cards ->
                if (row > 0) Spacer(Modifier.height(10.dp))
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    cards.forEachIndexed { col, card ->
                        val index = row * columns + col
                        Column(Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(18.dp))
                            .background(cardColor)
                            .clickable(role = Role.Button) { onCard(card) }
                            .padding(horizontal = if (narrow) 10.dp else 14.dp, vertical = if (compact) 10.dp else 14.dp)) {
                            if (!short) {
                                Icon(icons[index], contentDescription = null, tint = when (index) {
                                    0 -> colors.primary
                                    1 -> Color(0xFF8462D0)
                                    2 -> Color(0xFF158779)
                                    else -> Color(0xFFC46748)
                                }, modifier = Modifier.size(if (compact) 18.dp else 22.dp))
                                Spacer(Modifier.height(if (compact) 4.dp else 8.dp))
                            }
                            Text(card.title, fontSize = if (narrow) 14.sp else 15.sp, lineHeight = 21.sp,
                                color = colors.onSurface, fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text(if (roomy || singleColumn) card.summary else card.twoLineSummary, fontSize = if (narrow) 12.sp else 13.sp, lineHeight = 18.sp,
                                color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun QuickPromptStrip(
    templates: List<CustomQuickPrompt>,
    enabled: Boolean,
    onOpenPrompts: () -> Unit,
    onSend: (CustomQuickPrompt) -> Unit
) {
    LazyRow(
        modifier = Modifier.widthIn(max = 720.dp).fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item {
            TextButton(onClick = onOpenPrompts) {
                Icon(Icons.Rounded.Tune, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(if (templates.isEmpty()) "提示词与快捷模板" else "管理模板")
            }
        }
        items(templates, key = { it.id }) { item ->
            SuggestionChip(
                enabled = enabled,
                onClick = { onSend(item) },
                shape = CircleShape,
                label = {
                    Text(item.title, Modifier.widthIn(max = 180.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                icon = if (item.captureCanvas) {
                    { Icon(Icons.Rounded.CropFree, "附带画布截图", Modifier.size(16.dp)) }
                } else null
            )
        }
    }
}
