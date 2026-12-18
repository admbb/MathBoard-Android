package com.mathboard.nativeapp.ui.gemini

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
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
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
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
    val prefs = remember(context) { com.mathboard.nativeapp.storage.SettingsRepository(context) }
    LaunchedEffect(state) {
        if (!state.wheelPreferencesLoaded) {
            state.wheelPinned = prefs.brushPinned
            state.wheelExpanded = state.wheelPinned
            state.wheelPreferencesLoaded = true
        }
    }
    val density = LocalDensity.current
    val availableWidth = LocalConfiguration.current.screenWidthDp.dp
    val haptic = LocalHapticFeedback.current
    val palette = if (tool == ToolType.HIGHLIGHTER) ToolPresets.markerColors else
        listOf(0xff111827.toInt(), 0xff1d4ed8.toInt(), 0xffc92a2a.toInt(),
            0xff1b7f4b.toInt(), 0xff6d28d9.toInt(), 0xffb45309.toInt())
    val currentSize = when (tool) {
        ToolType.ERASER -> state.eraserRadius
        ToolType.HIGHLIGHTER -> state.highlighterWidth
        else -> state.activeWidth
    }
    val displayed = ToolSize.diameter(tool, state.activeWidth, state.penNibStyle, state.pencilGrade,
        state.highlighterWidth, state.eraserRadius, state.canvasZoom)
    val sizeRange = when (tool) {
        ToolType.ERASER -> 6f..80f
        ToolType.HIGHLIGHTER -> 8f..44f
        else -> 1f..20f
    }
    fun updateSize(value: Float) {
        val size = value.coerceIn(sizeRange.start, sizeRange.endInclusive)
        when (tool) {
            ToolType.ERASER -> actions.onChangeEraserRadius(size)
            ToolType.HIGHLIGHTER -> actions.onChangeHighlighterWidth(size)
            else -> actions.onChangeWidth(size)
        }
    }
    val theme = MaterialTheme.colorScheme
    // Let the quadrant reach the screen edge. Keep controls clear of button navigation.
    val expandedWheel = state.wheelExpanded
    val bars = WindowInsets.navigationBars
    val gestureBar = bars.getBottom(density) <= with(density) { 28.dp.roundToPx() }
    val safeSides = if (gestureBar) WindowInsetsSides.Start
        else WindowInsetsSides.Bottom + WindowInsetsSides.Start
    Box(Modifier.align(Alignment.BottomStart)
        .windowInsetsPadding(bars.only(safeSides))
) {
        val progress by animateFloatAsState(if(expandedWheel) 1f else 0f,
            tween(265,easing=FastOutSlowInEasing),label="画笔圆盘")
        val inset = if(gestureBar) with(density){bars.getBottom(density).toDp()} else 0.dp
        Box(Modifier.size(200.dp),contentAlignment=Alignment.BottomStart) {
        if (progress<1f) {
            Surface(Modifier.padding(bottom=inset).size(48.dp).graphicsLayer {
                alpha=(1f-progress*2.4f).coerceIn(0f,1f)
            }.systemGestureExclusion().clip(CircleShape).clickable {
                state.wheelExpanded = true }
                .semantics { contentDescription = "展开画笔圆盘" }, shape = CircleShape,
                color = theme.surfaceContainerLow, shadowElevation = 5.dp) {
                Box(contentAlignment = Alignment.Center) {
                    if (tool == ToolType.ERASER) Icon(Icons.Rounded.AutoFixNormal, "橡皮", Modifier.size(22.dp))
                    else Box(Modifier.size(21.dp).background(Color(state.activeColor), CircleShape))
                }
            }
        }
        if(progress>0f) {
            Box(Modifier.size(200.dp).graphicsLayer {
                transformOrigin=TransformOrigin(0f,1f)
                scaleX=.24f+.76f*progress
                scaleY=scaleX
                translationY=-inset.toPx()*(1f-progress)
                alpha=(progress*2.4f).coerceIn(0f,1f)
            }) {
                val surface = theme.surfaceContainerLow.copy(alpha = .97f)
                val outline = theme.outlineVariant
                Canvas(Modifier.fillMaxSize()) {
                    val r = 196.dp.toPx()
                    val bounds = Size(r * 2, r * 2)
                    val origin = Offset(0f - r, size.height - r)
                    drawArc(surface, 270f, 90f, false, Offset(-172.dp.toPx(),size.height-172.dp.toPx()), Size(344.dp.toPx(),344.dp.toPx()),style=Stroke(48.dp.toPx()))
                    drawArc(outline, 270f, 90f, false, origin, bounds, style = Stroke(1.dp.toPx()))
                    val inner = 148.dp.toPx()
                    val innerOrigin = Offset(0f - inner, size.height - inner)
                    drawArc(theme.surfaceContainerLow.copy(alpha = .66f), 270f, 90f, true, innerOrigin, Size(inner * 2, inner * 2))
                    drawArc(outline.copy(alpha = .55f), 270f, 90f, false, innerOrigin, Size(inner * 2, inner * 2), style = Stroke(1.dp.toPx()))
                }
                @Composable fun endpoint(x: Float, y: Float, label: String, action: () -> Unit,
                                          icon: @Composable () -> Unit) {
                    Box(Modifier.offset(x.dp, y.dp).size(30.dp).systemGestureExclusion().clip(CircleShape)
                        .background(if (label == "取消固定圆盘") Color(0xff4271c7) else theme.surfaceContainerHigh).clickable(onClick = action)
                        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) { icon() }
                }
                endpoint(6f, 14f, if (state.wheelPinned) "取消固定圆盘" else "固定圆盘", {
                    state.wheelPinned = !state.wheelPinned
                    if (!state.wheelPinned) state.wheelExpanded = false
                    prefs.brushPinned = state.wheelPinned
                }) { Icon(if(state.wheelPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin, null, Modifier.size(17.dp).rotate(if(state.wheelPinned) 0f else 45f),
                    if (state.wheelPinned) Color.White else theme.onSurfaceVariant) }
                endpoint(155f, 164f, "画笔设置", { state.wheelSettings = !state.wheelSettings }) {
                    Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp), theme.onSurfaceVariant)
                }
                val count = if (tool == ToolType.ERASER) 2 else palette.size
                repeat(count) { i ->
                    val point = WheelLayout.quarterPoint(90f * (i + 1) / (count + 1))
                    val x = point.x
                    val y = point.y
                    val selected = if (tool == ToolType.ERASER) state.eraserMode.ordinal == i else palette[i] == state.activeColor
                    val dotSize = if (selected) 30f else 23f
                    Box(Modifier.offset((x - dotSize / 2).dp, (y - dotSize / 2).dp).size(dotSize.dp)
                        .clip(CircleShape).background(if (tool == ToolType.ERASER) theme.surfaceContainerHigh else Color(palette[i]))
                        .border(if (selected) 2.dp else 1.dp, if (selected) Color.White else theme.outlineVariant, CircleShape)
                        .then(if (selected) Modifier.border(1.5.dp, theme.primary, CircleShape).padding(1.5.dp).border(2.dp, Color.White, CircleShape) else Modifier)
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
                    .size(100.dp).systemGestureExclusion().clip(CircleShape)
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
                            updateSize(dragValue)
                        }
                    }.semantics {
                        contentDescription = "左右滑动调整大小，屏幕直径 ${"%.1f".format(displayed)} 像素"
                        progressBarRangeInfo = ProgressBarRangeInfo(currentSize.coerceIn(sizeRange), sizeRange)
                        setProgress { value -> updateSize(value); true }
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(if (tool == ToolType.ERASER) Icons.Rounded.AutoFixNormal else Icons.Rounded.Edit,
                        null, Modifier.size(20.dp), tint = if (tool == ToolType.ERASER) theme.onSurface else Color(state.activeColor))
                    Text("${"%.1f".format(displayed)} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    val fraction = ((currentSize-sizeRange.start)/(sizeRange.endInclusive-sizeRange.start)).coerceIn(0f,1f)
                    Canvas(Modifier.width(78.dp).height(19.dp)) {
                        val end = Offset(size.width,center.y)
                        val thumb = Offset(size.width*fraction,center.y)
                        drawLine(theme.outlineVariant, Offset(0f,center.y),end,3.dp.toPx(),StrokeCap.Round)
                        drawLine(theme.onSurfaceVariant, Offset(0f,center.y),thumb,3.dp.toPx(),StrokeCap.Round)
                        drawCircle(theme.outline,6.dp.toPx(),thumb)
                        drawCircle(theme.surface,5.dp.toPx(),thumb)
                    }
                    Text("左右滑动调节粗细",fontSize=9.sp,lineHeight=12.sp,color=theme.onSurfaceVariant)
                }
            }
        }
        }
        AnimatedVisibility(state.wheelExpanded && state.wheelSettings, enter = fadeIn(), exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart).navigationBarsPadding()
                .offset(x = (availableWidth - 280.dp).coerceIn(0.dp, 200.dp))
                .width(minOf(272.dp, (availableWidth - 16.dp).coerceAtLeast(1.dp))).heightIn(max = 340.dp)) {
            Surface(shape = RoundedCornerShape(18.dp), color = theme.surfaceContainerLow, shadowElevation = 8.dp) {
                ToolOptions(state, actions, wheelSettings = true)
            }
        }
    }
}
