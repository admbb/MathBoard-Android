package com.mathboard.nativeapp.ui.gemini

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.canvas.ToolSize
import com.mathboard.nativeapp.model.*
import kotlin.math.*

@Composable
internal fun BoxScope.BrushWheel(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val tool = state.activeTool
    if (tool !in listOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER, ToolType.ERASER)) return
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("canvas_tools", 0) }
    LaunchedEffect(Unit) { state.wheelPinned = prefs.getBoolean("wheel_pinned", false) }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val palette = if (tool == ToolType.HIGHLIGHTER) ToolPresets.markerColors else
        (state.quickColors + listOf(0xff1c1c1e.toInt(), 0xffd31e24.toInt(), 0xff1455c6.toInt(),
            0xff116b48.toInt(), 0xff7c3aed.toInt())).distinct().take(6)
    val currentSize = when (tool) {
        ToolType.ERASER -> state.eraserRadius
        ToolType.HIGHLIGHTER -> state.highlighterWidth
        else -> state.activeWidth
    }
    val displayed = ToolSize.diameter(tool, state.activeWidth, state.penNibStyle, state.pencilGrade,
        state.highlighterWidth, state.eraserRadius, state.canvasZoom)
    val theme = MaterialTheme.colorScheme
    Box(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 4.dp, bottom = 4.dp)) {
        Crossfade(targetState = state.wheelExpanded, label = "brush wheel") { expanded ->
        if (!expanded) {
            Surface(Modifier.size(48.dp).clip(CircleShape).clickable { state.wheelExpanded = true }
                .semantics { contentDescription = "展开画笔圆盘" }, shape = CircleShape,
                color = theme.surfaceContainerLow, shadowElevation = 5.dp) {
                Box(contentAlignment = Alignment.Center) {
                    if (tool == ToolType.ERASER) Icon(Icons.Rounded.AutoFixNormal, "橡皮", Modifier.size(22.dp))
                    else Box(Modifier.size(21.dp).background(Color(state.activeColor), CircleShape))
                }
            }
        } else {
            Box(Modifier.size(200.dp).systemGestureExclusion()) {
                val surface = theme.surfaceContainerLow.copy(alpha = .97f)
                val outline = theme.outlineVariant
                Canvas(Modifier.fillMaxSize()) {
                    val inset = 30.dp.toPx()
                    val r = size.width - inset
                    val bounds = Size(r * 2, r * 2)
                    val origin = Offset(-r, size.height - r)
                    drawArc(outline, 270f, 90f, false, origin, bounds, style = Stroke(38.dp.toPx(), cap = StrokeCap.Round))
                    drawArc(surface, 270f, 90f, false, origin, bounds, style = Stroke(36.dp.toPx(), cap = StrokeCap.Round))
                }
                @Composable fun endpoint(x: Float, y: Float, label: String, action: () -> Unit,
                                          icon: @Composable () -> Unit) {
                    Box(Modifier.offset(x.dp, y.dp).size(36.dp).clip(CircleShape)
                        .background(if (label == "取消固定圆盘") theme.primary else theme.surfaceContainerHigh).clickable(onClick = action)
                        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { icon() }
                }
                endpoint(2f, 0f, if (state.wheelPinned) "取消固定圆盘" else "固定圆盘", {
                    state.wheelPinned = !state.wheelPinned
                    prefs.edit().putBoolean("wheel_pinned", state.wheelPinned).apply()
                }) { Icon(Icons.Rounded.PushPin, null, Modifier.size(18.dp),
                    if (state.wheelPinned) theme.onPrimary else theme.onSurfaceVariant) }
                endpoint(160f, 162f, "画笔设置", { state.wheelSettings = !state.wheelSettings }) {
                    Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp), theme.onSurfaceVariant)
                }
                val count = if (tool == ToolType.ERASER) 2 else palette.size
                repeat(count) { i ->
                    val angle = Math.toRadians(10.0 + (70.0 * (i + 1) / (count + 1)))
                    val x = (170 * sin(angle)).toFloat()
                    val y = (200 - 170 * cos(angle)).toFloat()
                    val selected = if (tool == ToolType.ERASER) state.eraserMode.ordinal == i else palette[i] == state.activeColor
                    Box(Modifier.offset((x - 14).dp, (y - 14).dp).size(28.dp)
                        .clip(CircleShape).background(if (tool == ToolType.ERASER) theme.surfaceContainerHigh else Color(palette[i]))
                        .border(if (selected) 2.dp else 1.dp, if (selected) theme.primary else theme.outlineVariant, CircleShape)
                        .clickable {
                            if (tool == ToolType.ERASER) actions.onChangeEraserMode(EraserMode.entries[i])
                            else actions.onSelectColor(palette[i])
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.wheelSettings = false
                            if (!state.wheelPinned) state.wheelExpanded = false
                        }.semantics { contentDescription = if (tool == ToolType.ERASER) EraserMode.entries[i].label else "颜色 ${i + 1}" },
                        contentAlignment = Alignment.Center) {
                        if (tool == ToolType.ERASER) Text(if (i == 0) "整" else "局", fontSize = 12.sp)
                    }
                }
                var dragValue by remember(tool) { mutableFloatStateOf(currentSize) }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp)
                    .size(100.dp).shadow(4.dp, CircleShape).clip(CircleShape)
                    .background(theme.surfaceContainerLow)
                    .pointerInput(tool) {
                        detectDragGestures(onDragStart = { dragValue = when (tool) {
                            ToolType.ERASER -> state.eraserRadius
                            ToolType.HIGHLIGHTER -> state.highlighterWidth
                            else -> state.activeWidth
                        } }) { change, amount ->
                            change.consume()
                            val delta = amount.x / density.density
                            dragValue = when (tool) {
                                ToolType.ERASER -> (dragValue + delta * .55f).coerceIn(6f, 80f)
                                ToolType.HIGHLIGHTER -> (dragValue + delta * .25f).coerceIn(8f, 44f)
                                else -> (dragValue + delta * .12f).coerceIn(1f, 20f)
                            }
                            when (tool) {
                                ToolType.ERASER -> actions.onChangeEraserRadius(dragValue)
                                ToolType.HIGHLIGHTER -> actions.onChangeHighlighterWidth(dragValue)
                                else -> actions.onChangeWidth(dragValue)
                            }
                        }
                    }.semantics { contentDescription = "左右滑动调整大小，屏幕直径 ${"%.1f".format(displayed)} 像素" },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(if (tool == ToolType.ERASER) Icons.Rounded.AutoFixNormal else Icons.Rounded.Edit,
                        null, Modifier.size(20.dp), tint = theme.primary)
                    Text("${"%.1f".format(displayed)} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("‹ ─ ›", fontSize = 12.sp, color = theme.onSurfaceVariant)
                }
            }
        }
        }
        AnimatedVisibility(state.wheelExpanded && state.wheelSettings, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart).offset(x = 200.dp).width(272.dp).heightIn(max = 340.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = theme.surfaceContainerLow, shadowElevation = 8.dp) {
                ToolOptions(state, actions, wheelSettings = true)
            }
        }
    }
}
