package com.mathboard.nativeapp.ui.gemini

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.luminance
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
            Surface(Modifier.padding(start = 12.dp, bottom = inset + 12.dp).size(48.dp).graphicsLayer {
                alpha=(1f-progress*2.4f).coerceIn(0f,1f)
            }.systemGestureExclusion().clip(CircleShape).clickable {
                state.wheelExpanded = true }
                .semantics { contentDescription = "展开画笔圆盘" }, shape = CircleShape,
                color = theme.surfaceContainerLow, border = BorderStroke(1.dp, theme.outlineVariant), shadowElevation = 5.dp) {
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
                translationX = 12.dp.toPx() * (1f - progress)
                translationY = -(inset + 12.dp).toPx() * (1f - progress)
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
                @Composable fun endpoint(x: Float, y: Float, label: String, active: Boolean, action: () -> Unit,
                                          icon: @Composable () -> Unit) {
                    Box(Modifier.offset(x.dp, y.dp).size(30.dp).systemGestureExclusion().clip(CircleShape)
                        .background(if (active) theme.primaryContainer else theme.surfaceContainerHigh).clickable(onClick = action)
                        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(LocalContentColor provides
                            if (active) theme.onPrimaryContainer else theme.onSurfaceVariant) { icon() }
                    }
                }
                endpoint(6f, 14f, if (state.wheelPinned) "取消固定圆盘" else "固定圆盘", state.wheelPinned, {
                    state.wheelPinned = !state.wheelPinned
                    if (!state.wheelPinned) state.wheelExpanded = false
                    prefs.brushPinned = state.wheelPinned
                }) { Icon(if(state.wheelPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin, null, Modifier.size(17.dp).rotate(if(state.wheelPinned) 0f else 45f)) }
                endpoint(155f, 164f, "画笔设置", state.wheelSettings, { state.wheelSettings = !state.wheelSettings }) {
                    Icon(Icons.Rounded.Settings, null, Modifier.size(18.dp))
                }
                val count = if (tool == ToolType.ERASER) 2 else palette.size
                repeat(count) { i ->
                    val point = WheelLayout.quarterPoint(90f * (i + 1) / (count + 1))
                    val x = point.x
                    val y = point.y
                    val selected = if (tool == ToolType.ERASER) state.eraserMode.ordinal == i else palette[i] == state.activeColor
                    val dotSize = if (selected) 30f else 23f
                    Box(Modifier.offset((x - dotSize / 2).dp, (y - dotSize / 2).dp).size(dotSize.dp)
                        .clip(CircleShape).clickable {
                            if (tool == ToolType.ERASER) actions.onChangeEraserMode(EraserMode.entries[i])
                            else actions.onSelectColor(palette[i])
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            state.wheelSettings = false
                            if (!state.wheelPinned) state.wheelExpanded = false
                        }.semantics { contentDescription = if (tool == ToolType.ERASER) EraserMode.entries[i].label else "颜色 ${i + 1}" }
                        .then(if (selected) Modifier.border(2.dp, theme.primary, CircleShape).padding(2.dp)
                            .background(if (theme.surface.luminance() < .5f) theme.surfaceContainerLow else Color.White, CircleShape)
                            .padding(2.dp) else Modifier)
                        .background(if (tool == ToolType.ERASER) theme.surfaceContainerHigh else Color(palette[i]), CircleShape)
                        .then(if (!selected && (tool == ToolType.ERASER || Color(palette[i]).luminance() > .82f))
                            Modifier.border(.5.dp, Color.Black.copy(alpha = .12f), CircleShape) else Modifier),
                        contentAlignment = Alignment.Center) {
                        if (tool == ToolType.ERASER) Text(if (i == 0) "整" else "局", fontSize = 12.sp)
                    }
                }
                var dragValue by remember(tool) { mutableFloatStateOf(currentSize) }
                Column(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp)
                    .size(84.dp).systemGestureExclusion().clip(CircleShape)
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
                        contentDescription = "沿弧或左右滑动调整大小，屏幕直径 ${"%.1f".format(displayed)} 像素"
                        progressBarRangeInfo = ProgressBarRangeInfo(currentSize.coerceIn(sizeRange), sizeRange)
                        setProgress { value -> updateSize(value); true }
                    },
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                    Icon(if (tool == ToolType.ERASER) Icons.Rounded.AutoFixNormal else Icons.Rounded.Edit,
                        null, Modifier.size(20.dp), tint = if (tool == ToolType.ERASER) theme.onSurface else Color(state.activeColor))
                    Text("${"%.1f".format(displayed)} px", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Text("沿弧调节粗细", fontSize = 9.sp, lineHeight = 12.sp, color = theme.onSurfaceVariant)
                }
                val startAngle = 286f
                val sweepAngle = 58f
                val range = sizeRange.endInclusive - sizeRange.start
                val fraction = ((currentSize - sizeRange.start) / range).coerceIn(0f, 1f)
                val trackTint = if (tool == ToolType.ERASER) theme.primary else Color(state.activeColor)
                // Clip before pointer input. The centre and transparent corners remain independent targets.
                val band = remember {
                    GenericShape { size, _ ->
                        val origin = Offset(0f, size.height)
                        arcTo(Rect(origin, size.width * .72f), 270f, 90f, true)
                        arcTo(Rect(origin, size.width * .41f), 360f, -90f, false)
                        close()
                    }
                }
                Canvas(Modifier.fillMaxSize().clip(band).systemGestureExclusion { coordinates ->
                    val margin = with(density) { 4.dp.toPx() }
                    val reach = with(density) { 72.dp.toPx() }
                    val bottom = coordinates.size.height.toFloat()
                    Rect(margin, bottom - reach, reach, bottom - margin)
                }.pointerInput(tool, actions) {
                    val height = size.height.toFloat()
                    fun adjust(pos: Offset) {
                        val degrees = Math.toDegrees(atan2((pos.y - height).coerceAtMost(0f),
                            pos.x.coerceAtLeast(0f)).toDouble()).toFloat() + 360f
                        val t = ((degrees - startAngle) / sweepAngle).coerceIn(0f, 1f)
                        updateSize(sizeRange.start + t * range)
                    }
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val distance = (down.position - Offset(0f, height)).getDistance()
                        if (distance !in 82.dp.toPx()..144.dp.toPx()) return@awaitEachGesture
                        down.consume()
                        adjust(down.position)
                        while (true) {
                            val move = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!move.pressed || move.isConsumed) break
                            move.consume()
                            adjust(move.position)
                        }
                    }
                }) {
                    val radius = 114.dp.toPx()
                    val origin = Offset(-radius, size.height - radius)
                    val bounds = Size(radius * 2, radius * 2)
                    val track = Stroke(4.dp.toPx(), cap = StrokeCap.Round)
                    drawArc(theme.outlineVariant, startAngle, sweepAngle, false, origin, bounds, style = track)
                    drawArc(trackTint, startAngle, sweepAngle * fraction, false, origin, bounds, style = track)
                    val angle = Math.toRadians((startAngle + sweepAngle * fraction).toDouble())
                    val thumb = Offset(radius * cos(angle).toFloat(), size.height + radius * sin(angle).toFloat())
                    drawCircle(theme.surface, 7.dp.toPx(), thumb)
                    drawCircle(trackTint, 7.dp.toPx(), thumb, style = Stroke(2.dp.toPx()))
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
