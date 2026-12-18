package com.mathboard.nativeapp.ui.gemini

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.ui.NotabilityTokens
import kotlin.math.abs

internal object ToolPresets {
    val ink = listOf(1.5f, 3.2f, 5f, 8f, 13f)
    val pencil = listOf(2.2f, 3.2f, 5f, 8f, 13f)
    val marker = listOf(10f, 14f, 18f, 28f, 40f)
    val eraser = listOf(12f, 18f, 26f, 44f, 64f)
    val laser = listOf(6f, 10f, 15f, 21f, 30f)
    val markerColors = listOf(0xFFFFD600, 0xFF72DE42, 0xFFFF69A4, 0xFF41B8FF, 0xFFFF8F26, 0xFFB487FF).map { it.toInt() }
    val laserColors = listOf(0xFFEF4444, 0xFF1471FF, 0xFF00BE67, 0xFFFF8300, 0xFFBA32FF, 0xFFFF267E).map { it.toInt() }
}

@Composable
internal fun ToolOptions(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions, wheelSettings: Boolean = false) {
    val tool = state.activeTool
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        when (tool) {
            ToolType.LASSO -> Segments(LassoMode.entries.map { it.label }, state.lassoMode.ordinal) {
                actions.onLassoMode(LassoMode.entries[it])
            }
            ToolType.ERASER -> {
                Segments(listOf("整笔", "局部"), state.eraserMode.ordinal) {
                    actions.onChangeEraserMode(EraserMode.entries[it])
                }
                if (wheelSettings) SizeDots(ToolPresets.eraser, state.eraserRadius, actions::onChangeEraserRadius)
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .toggleable(state.eraserHighlighterOnly, role = Role.Switch, onValueChange = actions::onToggleEraserHighlighterOnly)
                    .padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("仅擦除荧光笔", Modifier.weight(1f), fontSize = 14.sp)
                    Switch(checked = state.eraserHighlighterOnly, onCheckedChange = null)
                }
            }
            ToolType.PEN -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f)) {
                        Segments(listOf("钢笔尖", "圆珠", "书法"), state.penNibStyle.ordinal) {
                            actions.onChangePenNibStyle(PenNibStyle.entries[it])
                        }
                    }
                    ChoiceCycle("压感", listOf("轻", "中", "强"), listOf(.35f, .85f, 1f),
                        state.penPressureSensitivity, actions::onChangePenPressure)
                }
                if (wheelSettings) SizeDots(ToolPresets.ink, state.activeWidth, actions::onChangeWidth)
            }
            ToolType.PENCIL -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f)) {
                        Segments(PencilGrade.entries.map { it.label }, state.pencilGrade.ordinal) {
                            actions.onChangePencilGrade(PencilGrade.entries[it])
                        }
                    }
                    SmallChoice("侧锋", state.pencilTiltShading) {
                        actions.onTogglePencilTilt(!state.pencilTiltShading)
                    }
                }
                if (wheelSettings) SizeDots(ToolPresets.pencil, state.activeWidth, actions::onChangeWidth)
            }
            ToolType.HIGHLIGHTER -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f)) {
                        Segments(listOf("自由", "自动拉直"), if (state.highlighterStraight) 1 else 0) {
                            actions.onStraightHighlighter(it == 1)
                        }
                    }
                    ChoiceCycle("浓度", listOf("浅", "中", "深"), listOf(60, 92, 145),
                        state.highlighterAlpha, actions::onChangeHighlighterAlpha)
                }
                if (wheelSettings) SizeDots(ToolPresets.marker, state.highlighterWidth, actions::onChangeHighlighterWidth)
            }
            ToolType.LASER -> {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.weight(1f)) {
                        Segments(listOf("光点指示", "轨迹渐隐"), if (state.laserMode == LaserMode.DOT) 0 else 1) {
                            actions.onChangeLaserMode(if (it == 0) LaserMode.DOT else LaserMode.TRAIL)
                        }
                    }
                    if (state.laserMode == LaserMode.TRAIL) {
                        ChoiceCycle("拖尾", listOf("短", "中", "长"), listOf(800, 1300, 2400),
                            state.laserDurationMs, actions::onChangeLaserDuration)
                    }
                }
                SizeDots(ToolPresets.laser, state.laserRadius, actions::onChangeLaserRadius)
            }
            else -> if (tool.isGeometry) {
                ShapeOptions(state, actions)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SmallChoice(if (state.shapeDashed) "虚线" else "实线", state.shapeDashed) {
                        actions.onShapeStyle(!state.shapeDashed, state.shapeFilled, state.doubleArrow)
                    }
                    if (tool.canFill) SmallChoice("填充", state.shapeFilled) {
                        actions.onShapeStyle(state.shapeDashed, !state.shapeFilled, state.doubleArrow)
                    }
                    Box(Modifier.weight(1f)) { SizeDots(ToolPresets.ink, state.activeWidth, actions::onChangeWidth) }
                }
            }
        }
        if ((wheelSettings && tool.isHandwriting) || tool.isGeometry || tool == ToolType.LASER) {
            HorizontalDivider(color = colors.outlineVariant.copy(alpha = .55f), thickness = .6.dp)
            Swatches(state, actions)
        }
    }
}

@Composable
private fun Segments(labels: List<String>, index: Int, choose: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().selectableGroup().background(colors.surfaceContainerHigh, CircleShape).padding(3.dp)) {
        labels.forEachIndexed { i, label ->
            val active = i == index
            Box(Modifier.weight(1f).clip(CircleShape).background(if (active) colors.primary else Color.Transparent)
                .selectable(active, role = Role.Tab) { choose(i) }.heightIn(min = 30.dp),
                contentAlignment = Alignment.Center) {
                Text(label, fontSize = 13.sp, color = if (active) colors.onPrimary else colors.onSurfaceVariant,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal)
            }
        }
    }
}

@Composable
private fun SmallChoice(label: String, active: Boolean, click: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(Modifier.clip(CircleShape).background(if (active) colors.primaryContainer else colors.surfaceContainerHigh)
        .semantics { selected = active }.clickable(role = Role.Button, onClick = click)
        .heightIn(min = 34.dp).padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(label, fontSize = 12.sp, color = if (active) colors.onPrimaryContainer else colors.onSurfaceVariant)
    }
}

@Composable
private fun <T> ChoiceCycle(label: String, levels: List<String>, values: List<T>, value: T, select: (T) -> Unit) {
    val i = values.indexOf(value).coerceAtLeast(0)
    SmallChoice(label + " " + levels[i], false) { select(values[(i + 1) % values.size]) }
}

@Composable
private fun SizeDots(values: List<Float>, value: Float, choose: (Float) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selection = values.indices.minBy { abs(values[it] - value) }
    val sizes = listOf(5, 9, 14, 19, 25)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        values.forEachIndexed { i, preset ->
            val active = i == selection
            Box(Modifier.weight(1f).height(39.dp).clip(CircleShape)
                .semantics { contentDescription = "大小第${i+1}档" }
                .selectable(active, role = Role.RadioButton) { choose(preset) }, contentAlignment = Alignment.Center) {
                if (active) Box(Modifier.size(34.dp).border(1.8.dp, colors.primary, CircleShape))
                Box(Modifier.size(sizes[i].dp).background(if (active) colors.primary else colors.onSurface, CircleShape))
            }
        }
    }
}

@Composable
private fun Swatches(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val tool = state.activeTool
    val selectedColor = if (tool == ToolType.LASER) state.laserColor else state.activeColor
    val palette = when (tool) {
        ToolType.HIGHLIGHTER -> ToolPresets.markerColors
        ToolType.LASER -> ToolPresets.laserColors
        else -> state.quickColors + listOf(-1) + NotabilityTokens.curatedSwatches
    }
    val options = (palette + selectedColor).distinct()
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val scroll = rememberScrollState()
        val slots = if (maxWidth >= 280.dp) 7 else 6
        val step = maxWidth / slots
        val density = androidx.compose.ui.platform.LocalDensity.current
        LaunchedEffect(tool, slots) {
            val index = options.indexOf(selectedColor)
            if (index >= slots) scroll.scrollTo(with(density) { (step * (index - slots + 1)).roundToPx() })
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(scroll).selectableGroup(), verticalAlignment = Alignment.CenterVertically) {
            options.forEachIndexed { i, argb ->
                val active = selectedColor == argb
                val ink = Color(argb)
                Box(Modifier.width(step).height(37.dp).clip(CircleShape)
                    .semantics { contentDescription = "颜色${i+1}" }
                    .selectable(active, role = Role.RadioButton) {
                        if (tool == ToolType.LASER) actions.onChangeLaserColor(argb) else actions.onSelectColor(argb)
                    }, contentAlignment = Alignment.Center) {
                    if (active) Box(Modifier.size(34.dp).border(1.8.dp, colors.primary, CircleShape))
                    val swatch = if (tool == ToolType.HIGHLIGHTER)
                        ink.copy(alpha = .50f + state.highlighterAlpha / 400f) else ink
                    Box(Modifier.size(25.dp).background(swatch, CircleShape)
                        .border(.6.dp, colors.outlineVariant, CircleShape), contentAlignment = Alignment.Center) {
                        if (active) Icon(Icons.Rounded.Check, null, Modifier.size(16.dp),
                            if (ink.luminance() > .45f) Color.Black else Color.White)
                    }
                }
            }
        }
    }
}

@Composable
private fun ShapeOptions(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val colors = MaterialTheme.colorScheme
    val shapes = listOf(ToolType.LINE, ToolType.ARROW, ToolType.ARROW, ToolType.TRIANGLE, ToolType.RECT, ToolType.OVAL, ToolType.AXES)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        shapes.forEachIndexed { i, tool ->
            val both = i == 2
            val selected = state.activeTool == tool && (tool != ToolType.ARROW || state.doubleArrow == both)
            Box(Modifier.weight(1f).height(38.dp).clip(RoundedCornerShape(12.dp))
                .background(if (selected) colors.primaryContainer else Color.Transparent)
                .semantics { contentDescription = if (both) "双箭头" else tool.label }
                .selectable(selected, role = Role.RadioButton) {
                    actions.onSelectTool(tool)
                    if (tool == ToolType.ARROW) actions.onShapeStyle(state.shapeDashed, state.shapeFilled, both)
                }, contentAlignment = Alignment.Center) {
                ShapeGlyph(tool, both, if (selected) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}

@Composable
internal fun ShapeGlyph(tool: ToolType, double: Boolean, color: Color) {
    Canvas(Modifier.size(23.dp)) {
        val w = size.width
        val stroke = w * .083f
        fun point(x: Float, y: Float) = Offset(x*w, y*w)
        fun line(a: Float, b: Float, c: Float, d: Float) =
            drawLine(color, point(a,b), point(c,d), stroke, StrokeCap.Round)
        when (tool) {
            ToolType.RECT -> drawRect(color, point(.13f,.18f), androidx.compose.ui.geometry.Size(.74f*w,.64f*w), style = Stroke(stroke))
            ToolType.OVAL -> drawCircle(color, .37f*w, style = Stroke(stroke))
            ToolType.TRIANGLE -> drawPath(Path().apply {
                moveTo(.5f*w,.12f*w); lineTo(.9f*w,.84f*w); lineTo(.1f*w,.84f*w); close()
            }, color, style = Stroke(stroke))
            ToolType.AXES -> {
                line(.14f,.58f,.91f,.58f); line(.42f,.9f,.42f,.1f)
                line(.78f,.45f,.91f,.58f); line(.78f,.71f,.91f,.58f)
                line(.29f,.23f,.42f,.1f); line(.55f,.23f,.42f,.1f)
            }
            else -> {
                line(.16f,.84f,.84f,.16f)
                if (tool == ToolType.ARROW) {
                    line(.48f,.16f,.84f,.16f); line(.84f,.16f,.84f,.52f)
                    if (double) {
                        line(.16f,.48f,.16f,.84f); line(.16f,.84f,.52f,.84f)
                    }
                }
            }
        }
    }
}
