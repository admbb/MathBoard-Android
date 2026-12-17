package com.mathboard.nativeapp.ui.gemini

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.ui.NotabilityTokens

/**
 * Tool-specific settings bottom sheet triggered when tapping an already-selected
 * Pen, Pencil, Highlighter, Eraser, or Laser Pointer in the dock.
 */
@Composable
fun ToolSettingsSheet(
    tool: ToolType,
    state: GeminiWorkspaceState,
    actions: GeminiWorkspaceActions,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        when (tool) {
            ToolType.PEN -> PenSettingsContent(state, actions)
            ToolType.PENCIL -> PencilSettingsContent(state, actions)
            ToolType.HIGHLIGHTER -> HighlighterSettingsContent(state, actions)
            ToolType.ERASER -> EraserSettingsContent(state, actions, onDismiss)
            ToolType.LASER -> LaserSettingsContent(state, actions)
            else -> Unit
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun PenSettingsContent(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Text("钢笔笔尖与参数", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

    StrokePreviewBox(
        color = Color(state.activeColor),
        widthPx = when (state.penNibStyle) {
            PenNibStyle.BALLPOINT -> state.activeWidth * 2.0f
            PenNibStyle.CALLIGRAPHY -> state.activeWidth * 2.7f
            PenNibStyle.FOUNTAIN -> state.activeWidth * 2.2f
        }
    )

    Text("笔尖类型", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PenNibStyle.values().forEach { nib ->
            val sel = state.penNibStyle == nib
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .border(
                        if (sel) 1.8.dp else 1.dp,
                        if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { actions.onChangePenNibStyle(nib) }
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(nib.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (sel) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(15.dp))
                    }
                    Text(nib.desc, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
                }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("笔画宽度", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(value = state.activeWidth, onValueChange = { actions.onChangeWidth(it) }, valueRange = 1f..12f, modifier = Modifier.weight(1f))
        Text("${"%.1f".format(state.activeWidth)} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(1.5f, 2.5f, 4.0f, 6.0f).forEach { preset ->
            FilterChip(
                selected = kotlin.math.abs(state.activeWidth - preset) < 0.25f,
                onClick = { actions.onChangeWidth(preset) },
                label = { Text("${preset}px", fontSize = 12.sp) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("压感灵敏度", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(
            value = state.penPressureSensitivity,
            onValueChange = { actions.onChangePenPressure(it) },
            valueRange = 0f..1f,
            modifier = Modifier.weight(1f)
        )
        Text("${(state.penPressureSensitivity * 100).toInt()}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("长停自动拉直直线", fontSize = 14.sp)
        Switch(checked = state.autoStraighten, onCheckedChange = { actions.onToggleAutoStraighten(it) })
    }

    ColorSwatchStrip(
        colors = NotabilityTokens.curatedSwatches,
        selected = state.activeColor,
        onSelect = { actions.onSelectColor(it) }
    )
}

@Composable
private fun PencilSettingsContent(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Text("铅笔铅芯与质感", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

    StrokePreviewBox(
        color = Color(state.activeColor).copy(alpha = state.pencilGrade.alpha / 255f),
        widthPx = state.activeWidth * state.pencilGrade.widthScale * 2.1f
    )

    Text("铅芯硬度（2H 浅细 → 4B 深浓）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PencilGrade.values().forEach { grade ->
            FilterChip(
                selected = state.pencilGrade == grade,
                onClick = { actions.onChangePencilGrade(grade) },
                label = { Text(grade.label, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("铅笔粗细", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(value = state.activeWidth, onValueChange = { actions.onChangeWidth(it) }, valueRange = 1f..10f, modifier = Modifier.weight(1f))
        Text("${"%.1f".format(state.activeWidth)} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("S Pen 倾斜侧锋阴影", fontSize = 14.sp)
        Switch(checked = state.pencilTiltShading, onCheckedChange = { actions.onTogglePencilTilt(it) })
    }

    ColorSwatchStrip(
        colors = NotabilityTokens.curatedSwatches,
        selected = state.activeColor,
        onSelect = { actions.onSelectColor(it) }
    )
}

@Composable
private fun HighlighterSettingsContent(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val hlSwatches = remember {
        listOf(
            AndroidColor.parseColor("#FDE047"),
            AndroidColor.parseColor("#86EFAC"),
            AndroidColor.parseColor("#7DD3FC"),
            AndroidColor.parseColor("#F9A8D4"),
            AndroidColor.parseColor("#FDBA74"),
            AndroidColor.parseColor("#C4B5FD")
        )
    }

    Text("荧光笔设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

    StrokePreviewBox(
        color = Color(state.activeColor).copy(alpha = state.highlighterAlpha / 255f),
        widthPx = state.highlighterWidth * 1.15f
    )

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("笔头宽度", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(
            value = state.highlighterWidth,
            onValueChange = { actions.onChangeHighlighterWidth(it) },
            valueRange = 10f..40f,
            modifier = Modifier.weight(1f)
        )
        Text("${state.highlighterWidth.toInt()} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(12f, 18f, 26f, 34f).forEach { preset ->
            FilterChip(
                selected = kotlin.math.abs(state.highlighterWidth - preset) < 2f,
                onClick = { actions.onChangeHighlighterWidth(preset) },
                label = { Text("${preset.toInt()}px", fontSize = 12.sp) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("不透明度", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(
            value = state.highlighterAlpha.toFloat(),
            onValueChange = { actions.onChangeHighlighterAlpha(it.toInt()) },
            valueRange = 45f..175f,
            modifier = Modifier.weight(1f)
        )
        Text("${(state.highlighterAlpha * 100 / 255)}%", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Text("荧光色盘", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ColorSwatchStrip(colors = hlSwatches, selected = state.activeColor, onSelect = { actions.onSelectColor(it) })
}

@Composable
private fun EraserSettingsContent(
    state: GeminiWorkspaceState,
    actions: GeminiWorkspaceActions,
    onDismiss: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }

    Text("橡皮擦设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        EraserMode.values().forEach { mode ->
            val sel = state.eraserMode == mode
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        if (sel) 1.8.dp else 1.dp,
                        if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(16.dp)
                    )
                    .clickable { actions.onChangeEraserMode(mode) }
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(mode.label, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (sel) Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                    }
                    Text(mode.desc, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text("橡皮大小", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(
            value = state.eraserRadius,
            onValueChange = { actions.onChangeEraserRadius(it) },
            valueRange = 12f..64f,
            modifier = Modifier.weight(1f)
        )
        Text("${state.eraserRadius.toInt()} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }

    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("仅擦除荧光笔（保留钢笔笔记）", fontSize = 14.sp)
        Switch(checked = state.eraserHighlighterOnly, onCheckedChange = { actions.onToggleEraserHighlighterOnly(it) })
    }

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (!confirmClear) {
            OutlinedButton(
                onClick = { confirmClear = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.DeleteSweep, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("清空当前页全部内容", color = MaterialTheme.colorScheme.error)
            }
        } else {
            FilledTonalButton(onClick = { confirmClear = false }, modifier = Modifier.weight(1f)) {
                Text("取消")
            }
            Button(
                onClick = {
                    actions.onClearCurrentPage()
                    confirmClear = false
                    onDismiss()
                },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.weight(1f)
            ) {
                Text("确认清空当前页")
            }
        }
    }
}

@Composable
private fun LaserSettingsContent(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val laserColors = remember {
        listOf(
            AndroidColor.parseColor("#EF4444"),
            AndroidColor.parseColor("#3B82F6"),
            AndroidColor.parseColor("#22C55E"),
            AndroidColor.parseColor("#A855F7")
        )
    }

    Text("激光笔演示设置", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    Text("激光笔迹讲完自动渐隐消失，不会写入笔记或占用撤销记录。", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        LaserMode.values().forEach { mode ->
            val sel = state.laserMode == mode
            FilterChip(
                selected = sel,
                onClick = { actions.onChangeLaserMode(mode) },
                label = { Text(mode.label, fontSize = 13.sp, fontWeight = FontWeight.Medium) },
                modifier = Modifier.weight(1f)
            )
        }
    }

    Text("激光光束颜色", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    ColorSwatchStrip(colors = laserColors, selected = state.laserColor, onSelect = { actions.onChangeLaserColor(it) })

    Text("拖尾停留时长", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(800 to "0.8s 短", 1300 to "1.3s 标准", 2400 to "2.4s 长").forEach { (ms, label) ->
            FilterChip(
                selected = state.laserDurationMs == ms,
                onClick = { actions.onChangeLaserDuration(ms) },
                label = { Text(label, fontSize = 12.5.sp) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun StrokePreviewBox(color: Color, widthPx: Float) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 12.dp)) {
            val p = Path().apply {
                moveTo(0f, size.height * 0.72f)
                cubicTo(size.width * 0.22f, size.height * 0.1f, size.width * 0.38f, size.height * 0.92f, size.width * 0.58f, size.height * 0.45f)
                cubicTo(size.width * 0.76f, size.height * 0.1f, size.width * 0.88f, size.height * 0.68f, size.width, size.height * 0.42f)
            }
            drawPath(
                path = p,
                color = color,
                style = Stroke(width = widthPx.coerceIn(2f, 36f), cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
private fun ColorSwatchStrip(colors: List<Int>, selected: Int, onSelect: (Int) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(vertical = 2.dp)) {
        items(colors) { c ->
            val sel = c == selected
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .border(if (sel) 2.4.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .padding(3.dp)
                    .clickable { onSelect(c) }
            ) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(c)))
                if (sel) {
                    Icon(Icons.Rounded.Check, contentDescription = "已选中", tint = Color.White, modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
