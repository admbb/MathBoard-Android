package com.mathboard.nativeapp.ui.gemini

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.mathboard.nativeapp.model.*

internal val ToolType.dockKey get() = if (isGeometry) ToolType.ARROW else this

// Only the dock, pager and open bubble receive touches. Canvas DOWN still passes through.
@Composable
internal fun CanvasToolDock(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val context = LocalContext.current
    val prefs = remember(context) { com.mathboard.nativeapp.storage.SettingsRepository(context) }
    var savedEdge by remember { mutableStateOf(DockEdge.entries.find {
        it.name == prefs.dockEdge
    } ?: DockEdge.BOTTOM) }
    key(savedEdge,state.compare != null) {
        DockLayout(state, actions, if (state.compare != null && savedEdge == DockEdge.TOP) DockEdge.BOTTOM else savedEdge) { next ->
            savedEdge = next
            prefs.dockEdge = next.name
        }
    }
}

@Composable
private fun DockLayout(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions,
                       edge: DockEdge, onDock: (DockEdge) -> Unit) {
    val density = LocalDensity.current
    val anchors = remember { mutableStateMapOf<ToolType, Offset>() }
    var origin by remember { mutableStateOf(Offset.Zero) }
    var handle by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var drag by remember { mutableStateOf<Offset?>(null) }
    var grab by remember { mutableStateOf(Offset.Zero) }
    var dockSize by remember { mutableStateOf(IntSize.Zero) }
    var pagerSize by remember { mutableStateOf(IntSize.Zero) }
    val active = state.activeTool.dockKey
    val open = state.activeToolSettingsTarget
    fun dismissOptions() { state.activeToolSettingsTarget = null }
    var back by remember(open) { mutableFloatStateOf(0f) }
    PredictiveBackHandler(enabled = open != null) { events ->
        try {
            events.collect { back = it.progress }
            dismissOptions()
        } finally { back = 0f }
    }
    val elevation by animateDpAsState(if (drag == null) 6.dp else 12.dp, spring(stiffness = 540f))

    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()
        .then(if (state.hideStatusBar) Modifier else Modifier.statusBarsPadding())
        .padding(top = if (edge == DockEdge.TOP) 10.dp else 64.dp, start = 10.dp, end = 10.dp, bottom = 10.dp)
        .onGloballyPositioned { origin = it.positionInRoot() }) {
        val vertical = edge == DockEdge.LEFT || edge == DockEdge.RIGHT
        val scroll = rememberScrollState()
        LaunchedEffect(scroll.isScrollInProgress) { if (scroll.isScrollInProgress) dismissOptions() }
        val panel = state.sideSheetBounds?.takeIf { state.insertWide && state.activeSheet != null && state.activeSheet != WorkspaceSheet.BOOKSHELF }
            ?: state.insertBounds?.takeIf { state.insertOpen && state.insertWide }
            ?: state.geoBounds?.takeIf { state.geoGebraOpen && state.geoGebraWindowMode != AiWindowMode.MINIMIZED }
            ?: state.aiBounds?.takeIf { state.showGeminiAi && state.aiWindowMode != AiWindowMode.MINIMIZED }
        val gap = with(density) { 10.dp.toPx() }
        val screen = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val leftSpace = panel?.let { it.left - origin.x - gap } ?: screen
        val rightSpace = panel?.let { screen - it.right + origin.x - gap } ?: 0f
        // A near-full-width floating panel still leaves the bottom strip available.
        val span = maxOf(leftSpace, rightSpace).takeIf { it >= 18 * gap }?.coerceAtMost(screen) ?: screen
        val start = if (rightSpace > leftSpace) screen - span else 0f
        val end = start + span
        val topStart = maxOf(start, (state.topLeftBounds?.right ?: origin.x) - origin.x + gap).coerceAtMost(end)
        val topEnd = minOf(end, (state.topRightBounds?.left ?: (origin.x + screen)) - origin.x - gap).coerceAtLeast(topStart)
        val wheelVisible = state.wheelExpanded && state.activeTool in listOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER, ToolType.ERASER)
        val wheelClearancePx by animateFloatAsState(
            if (edge == DockEdge.BOTTOM && wheelVisible) with(density) { 208.dp.toPx() } else 0f,
            spring(stiffness = 520f), label = "dockWheelClearance"
        )
        // Keep the measurement limit independent of the old width so a scrolling dock can shrink.
        val clearStart = maxOf(start, wheelClearancePx).coerceAtMost(maxOf(start, end - 10 * gap))
        val bottomStart = if (end - clearStart < dockSize.width) (end - dockSize.width).coerceAtLeast(start) else clearStart
        val dockStart = when (edge) {
            DockEdge.TOP -> topStart
            DockEdge.BOTTOM -> bottomStart
            else -> start
        }
        val dockEnd = if (edge == DockEdge.TOP) topEnd else end
        val dockSpan = (dockEnd - dockStart).coerceAtLeast(0f)
        val activeInk = Color(state.activeColor)
        val pagerWidth = maxOf(pagerSize.width.toFloat(), 16 * gap)
        val pagerHeight = maxOf(pagerSize.height.toFloat(), 4 * gap)
        val reserve = if (state.compare == null && edge == DockEdge.BOTTOM && end - clearStart > pagerWidth + 23 * gap) pagerWidth + gap else 0f
        val lowerPager = edge != DockEdge.BOTTOM || reserve > 0
        val pagerY = h - pagerHeight - if (lowerPager) 0f else 6 * gap
        if (state.compare == null) PagePill(state, actions, Modifier.align(Alignment.TopStart)
            .offset { IntOffset((end - pagerWidth).coerceAtLeast(0f).roundToInt(), pagerY.coerceAtLeast(0f).roundToInt()) }
            .onSizeChanged { pagerSize = it })

        val railHeight = (when {
            edge == DockEdge.RIGHT -> pagerY - gap
            edge == DockEdge.LEFT && wheelVisible -> h - with(density) { 205.dp.toPx() }
            else -> h
        }).coerceAtLeast(0f)
        val slot = if (vertical) with(density) {
            // 44 dp for grip and insets, 3 dividers, 14 tool buttons. Scroll on smaller screens.
            ((railHeight.toDp() - 65.dp) / 14).coerceIn(32.dp, 40.dp)
        } else 40.dp
        val w = dockSize.width.toFloat()
        val dh = dockSize.height.toFloat()
        val home = when (edge) {
            DockEdge.LEFT -> Offset(start, (railHeight - dh) / 2)
            DockEdge.RIGHT -> Offset(end - w, (railHeight - dh) / 2)
            DockEdge.TOP, DockEdge.BOTTOM ->
                Offset(minOf(dockStart + (dockSpan - w) / 2, dockEnd - reserve - w),
                    if (edge == DockEdge.TOP) 0f else h - dh)
        }
        val point = drag
        val target = point?.let {
            nearestDockEdge(it.x - start, it.y, span, h)
        }
        val pos = (point?.minus(grab) ?: home).let {
            Offset(it.x.coerceIn(start, maxOf(start, end - w)), it.y.coerceIn(0f, maxOf(0f, h - dh)))
        }
        if (target != null) {
            val horizontal = target == DockEdge.TOP || target == DockEdge.BOTTOM
            val length = minOf(if (horizontal) span else h, gap * 24)
            val x = if (horizontal) start + (span - length) / 2 else if (target == DockEdge.LEFT) start else end - gap / 2
            val y = if (!horizontal) (h - length) / 2 else if (target == DockEdge.TOP) 0f else h - gap / 2
            Box(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }
                .size(with(density) { (if (horizontal) length else gap / 2).toDp() },
                    with(density) { (if (horizontal) gap / 2 else length).toDp() })
                .background(MaterialTheme.colorScheme.primary, CircleShape))
        }

        val widthLimit = if (edge == DockEdge.BOTTOM) end - clearStart else dockSpan
        val dockModifier = Modifier.offset {
            // Measurement can complete before the next composition (e.g. waking from sleep).
            val measured = dockSize
            if (point == null && edge == DockEdge.BOTTOM)
                IntOffset((dockStart + (dockSpan - measured.width) / 2).coerceAtMost(dockEnd - reserve - measured.width)
                    .coerceAtLeast(start).roundToInt(), (h - measured.height).coerceAtLeast(0f).roundToInt())
            else IntOffset(pos.x.roundToInt(), pos.y.roundToInt())
        }
            .sizeIn(maxWidth = with(density) { (widthLimit - reserve).coerceAtLeast(0f).toDp() },
                maxHeight = with(density) { railHeight.toDp() }).onSizeChanged { dockSize = it }
        Surface(modifier = dockModifier, shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow,
            shadowElevation = elevation,
            border = BorderStroke(1.dp, if (point != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)) {
            val grip: @Composable () -> Unit = {
                val latestPos by rememberUpdatedState(pos)
                Box(Modifier.size(if (vertical) 40.dp else 32.dp, if (vertical) 32.dp else 40.dp)
                    .semantics { contentDescription = "拖动工具坞，当前停靠${edge.label}" }
                    .onGloballyPositioned { handle = it }
                    .pointerInput(edge, span, h) {
                        try {
                            detectDragGestures(
                                onDragStart = { local ->
                                    dismissOptions()
                                    val p = handle!!.localToRoot(local) - origin
                                    grab = p - latestPos
                                    drag = p
                                },
                                onDragCancel = { drag = null },
                                onDragEnd = {
                                    val next = drag?.let { nearestDockEdge(it.x - start, it.y, span, h) }
                                    drag = null
                                    if (next != null) onDock(next)
                                }
                            ) { change, _ ->
                                change.consume()
                                drag = handle!!.localToRoot(change.position) - origin
                            }
                        } finally { drag = null }
                    }, contentAlignment = Alignment.Center) {
                    Icon(if (vertical) Icons.Rounded.DragHandle else Icons.Rounded.DragIndicator,
                        null, Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            val tools: @Composable () -> Unit = {
                @Composable
                fun command(image: ImageVector, label: String, enabled: Boolean = true, press: () -> Unit) {
                    DockButton(label, false, slot, enabled = enabled, press = {
                        dismissOptions(); if (!state.insertPinned) state.insertOpen = false; press()
                    }) {
                        Icon(image, null, Modifier.size(21.dp), tint = it)
                    }
                }
                @Composable
                fun tool(key: ToolType, label: String = key.label, settings: Boolean = true,
                         glyph: @Composable (Color) -> Unit) {
                    DockButton(label, active == key, slot, modifier = Modifier.onGloballyPositioned {
                        anchors[key] = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                    }, press = {
                        if (!state.insertPinned) state.insertOpen = false
                        if (active == key && settings) {
                            state.activeToolSettingsTarget = if (open == key) null else key
                        } else {
                            dismissOptions()
                            if (active != key) actions.onSelectTool(if (key == ToolType.ARROW) state.lastShape else key)
                        }
                    }, glyph = glyph)
                }
                command(Icons.AutoMirrored.Rounded.Undo, "撤销", state.canUndo, actions::onUndo)
                command(Icons.AutoMirrored.Rounded.Redo, "重做", state.canRedo, actions::onRedo)
                DividerMark(vertical)
                tool(ToolType.PEN) { FountainPenIcon(if (active == ToolType.PEN) activeInk else it, it, 24.dp) }
                tool(ToolType.PENCIL) { WoodPencilIcon(if (active == ToolType.PENCIL) activeInk else it, it, 24.dp) }
                tool(ToolType.HIGHLIGHTER) {
                    HighlighterPenIcon(if (active == ToolType.HIGHLIGHTER) activeInk else Color(0xFFFFC524), it, 24.dp)
                }
                tool(ToolType.ERASER, if (state.eraserHighlighterOnly) "橡皮，仅擦除荧光笔" else "橡皮") {
                    Box {
                        EraserToolIcon(it, 24.dp)
                        if (state.eraserHighlighterOnly) Box(Modifier.align(Alignment.TopEnd).size(8.dp)
                            .background(Color(0xFFFFD600), CircleShape).border(.8.dp, Color(0xFFAB7B00), CircleShape))
                    }
                }
                tool(ToolType.LASER) { LaserPointerIcon(Color(state.laserColor), it, 24.dp) }
                DividerMark(vertical)
                tool(ToolType.ARROW, "箭头与几何图形") {
                    ShapeGlyph(state.lastShape, state.doubleArrow, it)
                }
                tool(ToolType.LASSO, state.lassoMode.label) {
                    Icon(if (state.lassoMode == LassoMode.FREE) Icons.Rounded.Gesture else Icons.Rounded.CropSquare, null, Modifier.size(22.dp), it)
                }
                tool(ToolType.POINTER, settings = false) { Icon(Icons.Rounded.NearMe, null, Modifier.size(22.dp), it) }
                tool(ToolType.HAND, settings = false) { Icon(Icons.Rounded.PanTool, null, Modifier.size(21.dp), it) }
                DividerMark(vertical)
                tool(ToolType.TEXT, settings = false) { Icon(Icons.Rounded.TextFields, null, Modifier.size(22.dp), it) }
                command(Icons.Rounded.Tune, "纸张与常用色") { state.activeSheet = WorkspaceSheet.BRUSH_PAPER }
                Box(Modifier.size(slot), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(minOf(slot, 34.dp)).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                        .clickable(role = Role.Button) {
                            dismissOptions()
                            if (state.insertWide) state.insertOpen = !state.insertOpen
                            else state.activeSheet = WorkspaceSheet.INSERT_HUB
                        },
                        contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Add, "插入", Modifier.size(22.dp), MaterialTheme.colorScheme.onPrimary)
                    }
                }
            }
            if (vertical) {
                Column(Modifier.padding(horizontal = 5.dp, vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    grip()
                    Column(Modifier.verticalScroll(scroll), horizontalAlignment = Alignment.CenterHorizontally) { tools() }
                }
            } else {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    grip()
                    Row(Modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) { tools() }
                }
            }
        }

        if (state.pagePull > 0) {
            val ready = state.pagePull == 100
            WorkspacePill(Modifier.align(Alignment.BottomCenter).padding(bottom = 72.dp)) {
                CircularProgressIndicator(progress = { state.pagePull / 100f }, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text((if (ready) "松手" else "继续上拉") + "新增第 ${state.pageCount + 1} 页",
                    Modifier.padding(8.dp), color = MaterialTheme.colorScheme.primary)
            }
        }

        val anchor = anchors[active]?.minus(origin)
        if (open == active && anchor != null && drag == null && span > 0f) {
            val idealWidth = when (active) {
                ToolType.LASSO -> 214.dp
                ToolType.ARROW -> 308.dp
                else -> 272.dp
            }
            val arrow = 9.dp
            val width = minOf(idealWidth + if (vertical) arrow else 0.dp,
                with(density) { (span - if (vertical) w else 0f).coerceAtLeast(0f).toDp() })
            val maxH = h - if (vertical) 0f else dh
            var measured by remember(active, edge) { mutableStateOf(IntSize.Zero) }
            val bw = with(density) { width.toPx() }
            val bh = measured.height
            val left = when (edge) {
                DockEdge.LEFT -> pos.x + w
                DockEdge.RIGHT -> pos.x - bw
                else -> anchor.x - bw / 2
            }.coerceIn(start, maxOf(start, end - bw))
            val top = when (edge) {
                DockEdge.TOP -> pos.y + dh
                DockEdge.BOTTOM -> pos.y - bh
                else -> anchor.y - bh / 2
            }.coerceIn(0f, maxOf(0f, h - bh))
            val tip = if (vertical) anchor.y - top else anchor.x - left
            val shape = remember(edge, tip, density) {
                bubbleShape(edge, tip, with(density) { arrow.toPx() }, with(density) { 19.dp.toPx() })
            }
            Surface(Modifier.offset { IntOffset(left.roundToInt(), top.roundToInt()) }
                .graphicsLayer { scaleX = 1f - back * .12f; scaleY = scaleX; alpha = 1f - back * .5f }
                .width(width).heightIn(max = with(density) { maxH.coerceAtLeast(0f).toDp() })
                .onSizeChanged { measured = it }, shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 8.dp, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Box(Modifier.padding(
                    start = if (edge == DockEdge.LEFT) arrow else 0.dp,
                    end = if (edge == DockEdge.RIGHT) arrow else 0.dp,
                    top = if (edge == DockEdge.TOP) arrow else 0.dp,
                    bottom = if (edge == DockEdge.BOTTOM) arrow else 0.dp
                )) {
                    if (width < idealWidth) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            Box(Modifier.width(idealWidth)) { ToolOptions(state, actions) }
                        }
                    } else ToolOptions(state, actions)
                }
            }
        }
    }
}

internal fun nearestDockEdge(x: Float, y: Float, width: Float, height: Float) =
    listOf(DockEdge.LEFT to x, DockEdge.RIGHT to width - x, DockEdge.TOP to y, DockEdge.BOTTOM to height - y)
        .minBy { it.second }.first

private fun bubbleShape(edge: DockEdge, tip: Float, arrow: Float, radius: Float) = GenericShape { size, _ ->
    val l = if (edge == DockEdge.LEFT) arrow else 0f
    val t = if (edge == DockEdge.TOP) arrow else 0f
    val r = size.width - if (edge == DockEdge.RIGHT) arrow else 0f
    val b = size.height - if (edge == DockEdge.BOTTOM) arrow else 0f
    val rad = minOf(radius, (r - l) / 4, (b - t) / 4)
    val limit = if (edge == DockEdge.LEFT || edge == DockEdge.RIGHT) b else r
    val m = tip.coerceIn(rad + arrow, maxOf(rad + arrow, limit - rad - arrow))
    moveTo(l + rad, t)
    if (edge == DockEdge.TOP) { lineTo(m - arrow, t); lineTo(m, 0f); lineTo(m + arrow, t) }
    lineTo(r - rad, t)
    quadraticTo(r, t, r, t + rad)
    if (edge == DockEdge.RIGHT) { lineTo(r, m - arrow); lineTo(size.width, m); lineTo(r, m + arrow) }
    lineTo(r, b - rad)
    quadraticTo(r, b, r - rad, b)
    if (edge == DockEdge.BOTTOM) { lineTo(m + arrow, b); lineTo(m, size.height); lineTo(m - arrow, b) }
    lineTo(l + rad, b)
    quadraticTo(l, b, l, b - rad)
    if (edge == DockEdge.LEFT) { lineTo(l, m + arrow); lineTo(0f, m); lineTo(l, m - arrow) }
    lineTo(l, t + rad)
    quadraticTo(l, t, l + rad, t)
    close()
}

@Composable
private fun DockButton(label: String, active: Boolean, slot: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, enabled: Boolean = true,
                       press: () -> Unit, glyph: @Composable (Color) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(slot).clip(CircleShape)
        .semantics { contentDescription = label; selected = active }
        .clickable(enabled = enabled, role = Role.Button, onClick = press), contentAlignment = Alignment.Center) {
        Box(Modifier.size(minOf(slot, 34.dp))
            .background(if (active) colors.primaryContainer else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center) {
            glyph(when {
                active -> colors.onPrimaryContainer
                enabled -> colors.onSurfaceVariant
                else -> colors.onSurfaceVariant.copy(alpha = 0.32f)
            })
        }
    }
}

@Composable
private fun DividerMark(vertical: Boolean) {
    Box((if (vertical) Modifier.padding(vertical = 3.dp).width(21.dp).height(1.dp)
        else Modifier.padding(horizontal = 5.dp).width(1.dp).height(21.dp))
        .background(MaterialTheme.colorScheme.outlineVariant))
}
