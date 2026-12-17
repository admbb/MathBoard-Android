package com.mathboard.nativeapp.ui.gemini

import androidx.activity.compose.BackHandler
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

// No Popup, dialog or full-screen touch handler. Only the two surfaces own hit regions.
@Composable
internal fun CanvasToolDock(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val density = LocalDensity.current
    val anchors = remember { mutableStateMapOf<ToolType, Float>() }
    val scroll = rememberScrollState()
    val active = state.activeTool.dockKey
    val open = state.activeToolSettingsTarget
    fun dismissOptions() { state.activeToolSettingsTarget = null }
    BackHandler(enabled = open != null) { dismissOptions() }
    LaunchedEffect(scroll.isScrollInProgress) { if (scroll.isScrollInProgress) dismissOptions() }

    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        val screen = maxWidth
        val ai = state.aiBounds?.takeIf {
            state.showGeminiAi && state.aiWindowMode != AiWindowMode.MINIMIZED &&
                it.bottom > with(density) { (maxHeight - 250.dp).toPx() }
        }
        val freeLeft = with(density) { ai?.left?.toDp() ?: screen }
        val freeRight = screen - with(density) { ai?.right?.toDp() ?: screen }
        val useRight = freeRight > freeLeft
        val available = maxOf(freeLeft, freeRight).coerceIn(0.dp, screen)
        val start = if (useRight) screen - available else 0.dp
        val span = (available - 16.dp).coerceAtLeast(0.dp)
        val activeInk = Color(state.activeColor)
        Box(Modifier.align(Alignment.BottomStart).offset(x = start + 8.dp)
            .width(span).padding(bottom = 10.dp), contentAlignment = Alignment.BottomCenter) {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 7.dp, border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Row(Modifier.horizontalScroll(scroll).padding(horizontal = 7.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    @Composable
                    fun command(image: ImageVector, label: String, enabled: Boolean = true, press: () -> Unit) {
                        DockButton(label, false, enabled = enabled, press = { dismissOptions(); press() }) {
                            Icon(image, null, Modifier.size(21.dp), tint = it)
                        }
                    }
                    @Composable
                    fun tool(key: ToolType, label: String = key.label, settings: Boolean = true,
                             glyph: @Composable (Color) -> Unit) {
                        DockButton(label, active == key, modifier = Modifier.onGloballyPositioned {
                            anchors[key] = it.positionInRoot().x + it.size.width / 2f
                        }, press = {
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
                    DividerMark()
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
                    DividerMark()
                    tool(ToolType.ARROW, "箭头与几何图形") {
                        ShapeGlyph(state.lastShape, state.doubleArrow, it)
                    }
                    tool(ToolType.LASSO, state.lassoMode.label) {
                        Icon(if (state.lassoMode == LassoMode.FREE) Icons.Rounded.Gesture else Icons.Rounded.CropSquare, null, Modifier.size(22.dp), it)
                    }
                    tool(ToolType.POINTER, settings = false) { Icon(Icons.Rounded.NearMe, null, Modifier.size(22.dp), it) }
                    tool(ToolType.HAND, settings = false) { Icon(Icons.Rounded.PanTool, null, Modifier.size(21.dp), it) }
                    DividerMark()
                    tool(ToolType.TEXT, settings = false) { Icon(Icons.Rounded.TextFields, null, Modifier.size(22.dp), it) }
                    command(Icons.Rounded.Tune, "纸张与常用色") { state.activeSheet = WorkspaceSheet.BRUSH_PAPER }
                    Box(Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                        Box(Modifier.size(34.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary)
                            .clickable(role = Role.Button) { dismissOptions(); state.activeSheet = WorkspaceSheet.INSERT_HUB },
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Add, "插入", Modifier.size(22.dp), MaterialTheme.colorScheme.onPrimary)
                        }
                    }
                }
            }
        }

        val center = anchors[active]
        if (open == active && center != null && span > 0.dp) {
            val width = minOf(span, when (active) {
                ToolType.LASSO -> 214.dp
                ToolType.ARROW -> 308.dp
                else -> 272.dp
            })
            val x = with(density) { center.toDp() }
            val left = (x - width / 2).coerceIn(start + 8.dp, start + 8.dp + (span - width).coerceAtLeast(0.dp))
            val tip = with(density) { (x - left).toPx() }
            val radius = with(density) { 19.dp.toPx() }
            val height = with(density) { 9.dp.toPx() }
            val shape = remember(tip, radius) {
                GenericShape { size, _ ->
                    val bottom = size.height - height
                    val r = minOf(radius, size.width / 4)
                    val mid = tip.coerceIn(r + height, maxOf(r + height, size.width - r - height))
                    moveTo(r, 0f)
                    lineTo(size.width - r, 0f)
                    quadraticTo(size.width, 0f, size.width, r)
                    lineTo(size.width, bottom - r)
                    quadraticTo(size.width, bottom, size.width - r, bottom)
                    lineTo(mid + height, bottom)
                    lineTo(mid, size.height)
                    lineTo(mid - height, bottom)
                    lineTo(r, bottom)
                    quadraticTo(0f, bottom, 0f, bottom - r)
                    lineTo(0f, r)
                    quadraticTo(0f, 0f, r, 0f)
                    this.close()
                }
            }
            Surface(modifier = Modifier.align(Alignment.BottomStart).offset(x = left, y = (-63).dp)
                .width(width).heightIn(max = (maxHeight - 66.dp).coerceAtLeast(0.dp)),
                shape = shape, color = MaterialTheme.colorScheme.surfaceContainerLow,
                shadowElevation = 8.dp, border = BorderStroke(0.6.dp, MaterialTheme.colorScheme.outlineVariant)) {
                Box(Modifier.padding(bottom = 9.dp)) {
                    if (width < 256.dp && active != ToolType.LASSO) {
                        Row(Modifier.horizontalScroll(rememberScrollState())) {
                            Box(Modifier.width(if (active == ToolType.ARROW) 308.dp else 272.dp)) {
                                ToolOptions(state, actions)
                            }
                        }
                    } else ToolOptions(state, actions)
                }
            }
        }
    }
}

@Composable
private fun DockButton(label: String, active: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true,
                       press: () -> Unit, glyph: @Composable (Color) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.size(40.dp).clip(CircleShape)
        .background(if (active) colors.primaryContainer else Color.Transparent)
        .semantics { contentDescription = label; selected = active }
        .clickable(enabled = enabled, role = Role.Button, onClick = press), contentAlignment = Alignment.Center) {
        glyph(when {
            active -> colors.primary
            enabled -> colors.onSurfaceVariant
            else -> colors.onSurfaceVariant.copy(alpha = 0.32f)
        })
    }
}

@Composable
private fun DividerMark() {
    Box(Modifier.padding(horizontal = 5.dp).width(1.dp).height(21.dp)
        .background(MaterialTheme.colorScheme.outlineVariant))
}
