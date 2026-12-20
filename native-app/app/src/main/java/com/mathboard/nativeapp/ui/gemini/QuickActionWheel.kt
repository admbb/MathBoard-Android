package com.mathboard.nativeapp.ui.gemini

import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.*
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.ToolType

// RoundedCornerShape clamps opposing corner radii to half the short side.
private val HalfDisc = androidx.compose.foundation.shape.GenericShape { size, _ ->
    arcTo(androidx.compose.ui.geometry.Rect(0f, 0f, size.width * 2, size.height), 90f, 180f, true)
    close()
}

private data class QuickItem(val label: String, val action: () -> Unit)

@Composable
internal fun BoxScope.QuickActionWheel(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val context = LocalContext.current
    val prefs = remember(context) { com.mathboard.nativeapp.storage.SettingsRepository(context) }
    var labels by remember { mutableStateOf(prefs.quickLabels) }
    LaunchedEffect(state) {
        if (!state.quickWheelPreferencesLoaded) {
            state.quickWheelPinned = prefs.quickPinned
            state.quickWheelExpanded = state.quickWheelPinned
            state.quickWheelPreferencesLoaded = true
        }
    }
    val occupied = (state.insertWide && (state.insertOpen || (state.activeSheet != null &&
        state.activeSheet != WorkspaceSheet.RENAME_DOC && state.activeSheet != WorkspaceSheet.BOOKSHELF))) ||
        (state.showGeminiAi && state.aiWindowMode != AiWindowMode.MINIMIZED) ||
        (state.geoGebraOpen && state.geoGebraWindowMode != AiWindowMode.MINIMIZED) ||
        state.activeVideoCard != null
    if (occupied) return
    val config = LocalConfiguration.current
    val showLabels = labels && config.screenWidthDp >= 600
    fun finishAction() {
        state.quickWheelSettings = false
        if (!state.quickWheelPinned) state.quickWheelExpanded = false
    }
    fun selectInk(action: () -> Unit) {
        if (!state.hasSelectedHandwriting) {
            actions.onSelectTool(ToolType.LASSO)
            Toast.makeText(context, "请先用套索选中手写笔迹", Toast.LENGTH_SHORT).show()
        } else action()
    }
    val items = listOf(
        QuickItem("图片") { actions.onPickGalleryImage() },
        QuickItem("公式") {
            state.editingFormulaId = null; state.formulaInitialLatex = ""; state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
        },
        QuickItem("绘图") { state.graphToEdit = null; state.activeSheet = WorkspaceSheet.RUST_CALC },
        QuickItem("几何") { actions.onToggleGeoGebra() },
        QuickItem("视频") { state.activeSheet = WorkspaceSheet.VIDEO_INSERT },
        QuickItem("转式") { selectInk { actions.onRunOcr() } },
        QuickItem("转字") { selectInk { actions.onConvertHandwritingToText() } },
        QuickItem("AI") {
            state.aiInitialIncludeCanvas = false
            if (state.aiWindowMode == AiWindowMode.MINIMIZED) state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
            state.showGeminiAi = true
        },
        QuickItem("计算") { state.activeSheet = WorkspaceSheet.CALCULATOR }
    )
    val scheme = MaterialTheme.colorScheme
    val dark = state.isDarkUi
    val ink = if (dark) scheme.onSurface else Color(0xff484660)
    val caption = if (dark) scheme.onSurfaceVariant else Color(0xff62616b)
    val open = state.quickWheelExpanded && !state.desk.expanded
    fun pin(value: Boolean) {
        state.quickWheelPinned = value
        state.quickWheelExpanded = value
        state.quickWheelSettings = false
        prefs.quickPinned = value
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val space = (maxHeight - 148.dp).coerceAtLeast(0.dp)
        val radius = minOf(210.dp, space / 2, maxWidth)
        val listMode = WheelLayout.quickNeedsList(radius.value * 2)
        val width = if (listMode) minOf(244.dp, maxWidth) else radius
        val height = if (listMode) minOf(maxHeight, maxOf(156.dp, space)) else radius * 2
        val outer = if (dark) scheme.surfaceContainerLow else scheme.surfaceContainer
        val inner = if (dark) scheme.surfaceContainerHigh else scheme.surface
        fun Modifier.actionOpacity(i: Int) =
            if (i in 5..6 && !state.hasSelectedHandwriting) alpha(.45f) else this
        fun slot(i: Int): Modifier {
            val p = WheelLayout.quickPoint(i, radius.value)
            return Modifier.offset(width - p.x.dp - 22.dp, height / 2 + p.y.dp - 22.dp).size(44.dp)
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = open, modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut()
        ) {
            val shape = if (listMode) RoundedCornerShape(18.dp)
                else HalfDisc
            // Clip BEFORE hit testing. The parent has no rectangular pointer handler.
            Box(Modifier.size(width, height).shadow(4.dp, shape).clip(shape)
                .background(outer).border(1.dp, scheme.outlineVariant, shape).pointerInput(Unit) {
                    awaitPointerEventScope { while (true) awaitPointerEvent() }
                }) {
                if (listMode) {
                    Column(Modifier.padding(end = 50.dp).verticalScroll(rememberScrollState())) {
                        items.forEachIndexed { i, item ->
                            Row(Modifier.actionOpacity(i).fillMaxWidth().height(48.dp).clickable(enabled = open) {
                                finishAction(); item.action()
                            }.padding(start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                ActionGlyph(i, ink)
                                Spacer(Modifier.width(8.dp))
                                Text(item.label, maxLines = 1, color = caption, fontSize = 13.sp)
                            }
                        }
                    }
                } else {
                    val r = radius * .56f
                    val step = HalfDisc
                    // Subtle ambient falloff toward the left complements the hardware shadow.
                    Canvas(Modifier.matchParentSize()) {
                        val mid = Offset(size.width, size.height / 2)
                        val edge = r.toPx()
                        val reach = edge + 15.dp.toPx()
                        drawRect(Brush.radialGradient(
                            0f to Color.Transparent, edge / reach to Color(0x160f1825),
                            (edge + 6.dp.toPx()) / reach to Color(0x080f1825),
                            1f to Color.Transparent, center = mid, radius = reach
                        ))
                    }
                    Box(Modifier.align(Alignment.CenterEnd).size(r, r * 2)
                        .shadow(7.dp, step, ambientColor = Color(0xff626577), spotColor = Color(0xff666779))
                        .background(inner, step))
                    items.forEachIndexed { i, item ->
                        Column(slot(i).actionOpacity(i).clip(CircleShape).clickable(enabled = open) {
                            finishAction(); item.action()
                        }.semantics { contentDescription = item.label },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center) {
                            ActionGlyph(i, ink)
                            if (showLabels) Text(item.label, fontSize = 10.sp, lineHeight = 12.sp,
                                maxLines = 1, color = caption)
                        }
                    }
                }
                val top = if (listMode) Modifier.align(Alignment.TopEnd).size(44.dp) else slot(9)
                val bottom = if (listMode) Modifier.align(Alignment.BottomEnd).size(44.dp) else slot(10)
                Box(top.clip(CircleShape).clickable(enabled = open) { pin(!state.quickWheelPinned) },
                    contentAlignment = Alignment.Center) {
                    val pinned = state.quickWheelPinned
                    Box(Modifier.size(28.dp).shadow(2.dp, CircleShape)
                        .background(if (pinned) scheme.primaryContainer else inner), contentAlignment = Alignment.Center) {
                        Icon(if (pinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                            if (pinned) "取消固定快捷转盘" else "固定快捷转盘",
                            Modifier.size(17.dp).rotate(if (pinned) 0f else 45f),
                            tint = if (pinned) scheme.onPrimaryContainer else caption)
                    }
                }
                Box(bottom, contentAlignment = Alignment.Center) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).clickable(enabled = open) {
                        state.quickWheelSettings = true
                    }, contentAlignment = Alignment.Center) {
                        Box(Modifier.size(28.dp).shadow(2.dp, CircleShape)
                            .background(if (state.quickWheelSettings) scheme.primaryContainer else inner),
                            contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Settings, "快捷转盘设置", Modifier.size(17.dp), tint = if (state.quickWheelSettings) scheme.onPrimaryContainer else caption)
                        }
                    }
                    DropdownMenu(expanded = open && state.quickWheelSettings,
                        onDismissRequest = { state.quickWheelSettings = false }) {
                        DropdownMenuItem(text = { Text(if (labels) "隐藏文字标签" else "显示文字标签") },
                            onClick = {
                                labels = !labels
                                prefs.quickLabels = labels
                                state.quickWheelSettings = false
                            })
                    }
                }
            }
        }
        val ear = HalfDisc
        Box(Modifier.align(Alignment.CenterEnd).size(44.dp, 56.dp).systemGestureExclusion()
            .clip(ear).clickable {
                if (open) pin(false) else {
                    if (state.desk.expanded) state.desk.retract()
                    state.quickWheelExpanded = true
                }
            }, contentAlignment = Alignment.CenterEnd) {
            Box(Modifier.size(if (open) 24.dp else 28.dp, 56.dp).shadow(2.dp, ear)
                .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center) {
                Icon(if (open) Icons.Rounded.ChevronRight else Icons.Rounded.ChevronLeft,
                    if (open) "收起快捷转盘" else "展开快捷转盘", Modifier.size(18.dp),
                    tint = scheme.onPrimaryContainer)
            }
        }
    }
}

// 24-unit artwork. Shared rounded strokes keep the compound pencil marks legible.
@Composable
private fun ActionGlyph(index: Int, tint: Color) {
    val pencil = "M2 18 L3 14 L15 2 Q16 1 17 2 L19 4 Q20 5 19 6 L7 18 L2 19 Z M13 4 L17 8 "
    val path = remember(index) {
        PathParser().parsePathString(when (index) {
            0 -> "M4 3 H20 Q23 3 23 6 V18 Q23 21 20 21 H4 Q1 21 1 18 V6 Q1 3 4 3 Z"
            1 -> "M19 3 H5 L14 12 L5 21 H19"
            2 -> "M1 21 Q5 23 6 16 L8 6 Q9 1 13 3 M3 10 H12 M12 13 Q15 10 17 16 Q19 22 22 19 M12 20 L22 11"
            3 -> "M12 1 V4 M10 9 L3 22 M14 9 L21 22 M4 11 Q10 20 20 12"
            4 -> "M3 5 H13 Q16 5 16 8 V16 Q16 19 13 19 H3 Q1 19 1 17 V7 Q1 5 3 5 Z M16 10 L22 6 V18 L16 14"
            5 -> pencil + "M23 12 H15 L20 17 L15 22 H23"
            6 -> pencil + "M14 12 H23 M18.5 12 V22"
            8 -> "M5 2 H19 Q21 2 21 4 V20 Q21 22 19 22 H5 Q3 22 3 20 V4 Q3 2 5 2 Z M6 5 H18 V9 H6 Z M7 13 H9 M15 13 H17 M7 17 H9 M15 17 H17"
            else -> "M12 5 Q13 14 21 15 Q13 16 12 24 Q11 16 3 15 Q11 14 12 5 Z M5 1 Q6 5 10 6 Q6 7 5 11 Q4 7 0 6 Q4 5 5 1 Z M19 0 L20 3 L23 4 L20 5 L19 8 L18 5 L15 4 L18 3 Z"
        }).toPath()
    }
    val mountains = remember { PathParser().parsePathString("M2 17 L8 11 L12 15 L17 10 L22 15 V20 H2 Z").toPath() }
    Canvas(Modifier.size(22.dp)) {
        scale(size.width / 24f, pivot = Offset.Zero) {
            val pen = Stroke(if (index == 5 || index == 6) 1.6f else 1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            if (index == 7) drawPath(path, tint) else drawPath(path, tint, style = pen)
            if (index == 0) {
                drawPath(mountains, tint)
                drawCircle(tint, 1.9f, Offset(7f, 8f))
            }
            if (index == 3) drawCircle(tint, 2.6f, Offset(12f, 6.5f), style = pen)
        }
    }
}
