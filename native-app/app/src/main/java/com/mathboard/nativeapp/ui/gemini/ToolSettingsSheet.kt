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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.canvas.ToolSize
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.InkStroke
import com.mathboard.nativeapp.model.StrokePoint
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.geometry.Offset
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

    LiveToolPreview(ToolType.PEN, state, actions)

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
        Slider(value = state.activeWidth, onValueChange = { actions.onChangeWidth(it) }, valueRange = 1f..16f, modifier = Modifier.weight(1f))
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

    LiveToolPreview(ToolType.PENCIL, state, actions)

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
        Slider(value = state.activeWidth, onValueChange = { actions.onChangeWidth(it) }, valueRange = 1f..16f, modifier = Modifier.weight(1f))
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

    LiveToolPreview(ToolType.HIGHLIGHTER, state, actions)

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
    LiveToolPreview(ToolType.ERASER, state, actions)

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
        Text("橡皮直径", fontSize = 13.5.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.width(10.dp))
        Slider(
            value = state.eraserRadius * 2f,
            onValueChange = { actions.onChangeEraserRadius(it / 2f) },
            valueRange = 24f..128f,
            modifier = Modifier.weight(1f)
        )
        Text("${(state.eraserRadius * 2).toInt()} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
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
internal fun LiveToolPreview(tool: ToolType, state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val diameter = ToolSize.diameter(
        tool = tool,
        width = state.activeWidth,
        nib = state.penNibStyle,
        grade = state.pencilGrade,
        highlighter = state.highlighterWidth,
        eraserRadius = state.eraserRadius,
        zoom = state.canvasZoom
    )
    val erase = tool == ToolType.ERASER
    val ink = Color(state.activeColor)
    val accent = MaterialTheme.colorScheme.primary
    val paper = if (!erase && ink.luminance() > .76f) Color(0xFF29303C) else Color(0xFFFAFAF9)
    val zoom = state.canvasZoom
    val pressure = state.penPressureSensitivity
    val alpha = when (tool) {
        ToolType.HIGHLIGHTER -> state.highlighterAlpha
        ToolType.PENCIL -> state.pencilGrade.alpha
        else -> 255
    }
    val tilt = state.pencilTiltShading
    val nib = state.penNibStyle
    val heightDp = with(androidx.compose.ui.platform.LocalDensity.current) { (diameter + 74f).toDp().coerceAtLeast(86.dp) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(if (erase) "实际擦除直径" else "实际笔尖直径 · 画布 ${state.zoomPercent}%", fontSize = 13.sp)
            Text("${"%.1f".format(diameter)} 屏幕像素", color = accent, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
        }
        Canvas(Modifier.fillMaxWidth().height(heightDp).clip(RoundedCornerShape(16.dp)).background(paper)) {
            val mid = size.height / 2
            val w = size.width
            val step = 14.dp.toPx()
            val grid = Color(0x18808B98)
            for (i in 0..(w/step).toInt()) drawLine(grid, Offset(i*step,0f), Offset(i*step,size.height))
            for (i in 0..(size.height/step).toInt()) drawLine(grid, Offset(0f,i*step), Offset(w,i*step))
            val radius = diameter / 2
            if (erase) {
                val center = Offset(w / 2, mid)
                for (i in -1..1) {
                    val y = mid + i * 8.dp.toPx()
                    drawLine(Color(0xFF657796), Offset(w*.14f,y), Offset(w*.86f,y), 2.dp.toPx(), StrokeCap.Round)
                }
                drawCircle(paper, radius, center)
                drawCircle(accent.copy(alpha=.10f),radius,center)
                drawCircle(accent,radius-1f,center,style=Stroke(2f))
            } else {
                val x0 = maxOf(w*.14f, radius + 12f)
                drawCircle(ink.copy(alpha=alpha/255f), radius, Offset(x0,mid))
                val start = maxOf(w*.32f, x0 + 2*radius + 16f)
                val end = w-radius-15f
                val pts = MutableList(121) { i ->
                    val f = i / 120f
                    val wave = kotlin.math.sin(f * 2.0 * Math.PI).toFloat()
                    val p = .5f - .42f * wave * (if (tool == ToolType.PEN) pressure else 1f)
                    StrokePoint((start + (end-start)*f)/zoom, (mid + wave*22f)/zoom, p,
                        if (tool == ToolType.PENCIL && tilt) .55f*f else 0f)
                }
                drawIntoCanvas {
                    val native = it.nativeCanvas
                    native.save()
                    native.scale(zoom,zoom)
                    MathBoardCanvasView.drawSingleStroke(native, InkStroke(tool=tool,color=state.activeColor,
                        width=diameter/zoom,alpha=alpha,points=pts,nibStyle=nib),null)
                    native.restore()
                }
            }
        }
        if (erase) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(24,52,88,128).forEach { d ->
                    FilterChip(selected = kotlin.math.abs(d-diameter)<1f, onClick = { actions.onChangeEraserRadius(d/2f) },
                        label = { Text("$d px") })
                }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("左侧原大笔尖 · 右侧试写", fontSize=12.sp, color=MaterialTheme.colorScheme.onSurfaceVariant)
                if (diameter < 8f) {
                    Text("笔尖 × 6", fontSize=12.sp, color=accent)
                    Canvas(Modifier.size(26.dp)) { drawCircle(ink, diameter * 3f) }
                }
            }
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
