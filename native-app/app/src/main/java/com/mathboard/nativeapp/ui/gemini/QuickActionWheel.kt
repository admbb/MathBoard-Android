package com.mathboard.nativeapp.ui.gemini

import android.widget.Toast
import androidx.compose.animation.Crossfade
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mathboard.nativeapp.model.ToolType
import kotlin.math.cos
import kotlin.math.sin

private data class QuickItem(val label: String, val icon: ImageVector, val action: () -> Unit)

@Composable
internal fun BoxScope.QuickActionWheel(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("canvas_tools", 0) }
    var labels by remember { mutableStateOf(prefs.getBoolean("quick_wheel_labels", true)) }
    LaunchedEffect(state) {
        if (!state.quickWheelPreferencesLoaded) {
            state.quickWheelPinned = prefs.getBoolean("quick_wheel_pinned", false)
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
        if (!state.hasSelection || state.selectedCardType != null) {
            actions.onSelectTool(ToolType.LASSO)
            Toast.makeText(context, "请先用套索选中手写笔迹", Toast.LENGTH_SHORT).show()
        } else action()
    }
    val items = listOf(
        QuickItem("图片", Icons.Rounded.Image) { actions.onPickGalleryImage() },
        QuickItem("公式", Icons.Rounded.Functions) {
            state.editingFormulaId = null; state.formulaInitialLatex = ""; state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
        },
        QuickItem("计算绘图", Icons.Rounded.Calculate) { state.graphToEdit = null; state.activeSheet = WorkspaceSheet.RUST_CALC },
        QuickItem("GeoGebra", Icons.Rounded.ShowChart) { actions.onToggleGeoGebra() },
        QuickItem("视频笔记", Icons.Rounded.PlayCircleOutline) { state.activeSheet = WorkspaceSheet.VIDEO_INSERT },
        QuickItem("手写公式", Icons.Rounded.AutoStories) { selectInk { actions.onRunOcr() } },
        QuickItem("手写文字", Icons.Rounded.TextFields) { selectInk { actions.onConvertHandwritingToText() } },
        QuickItem("AI", Icons.Rounded.AutoAwesome) {
            state.aiInitialIncludeCanvas = false
            if (state.aiWindowMode == AiWindowMode.MINIMIZED) state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
            state.showGeminiAi = true
        }
    )
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        val height = minOf(420.dp, (maxHeight - 100.dp).coerceAtLeast(1.dp))
        val listMode = WheelLayout.quickNeedsList(height.value)
        val width = minOf(maxWidth, if (showLabels || listMode) 310.dp else 230.dp)
        val radius = height.value / 2f - 22f
        Box(Modifier.align(Alignment.CenterEnd).offset(y = 20.dp).width(width).height(height)) {
            Crossfade(targetState = state.quickWheelExpanded, modifier = Modifier.fillMaxSize(), label = "quick actions") { expanded ->
                if (expanded) {
                    Box(Modifier.fillMaxSize()) {
                        val background = scheme.surfaceContainerLow.copy(alpha = .96f)
                        val outline = scheme.outlineVariant
                        if (!listMode) Canvas(Modifier.fillMaxSize()) {
                            val r = size.height / 2 - 22.dp.toPx()
                            val bounds = Size(r * 2, r * 2)
                            val origin = Offset(size.width - r, size.height / 2 - r)
                            drawArc(outline, 90f, 180f, false, origin, bounds, style = Stroke(44.dp.toPx(), cap = StrokeCap.Round))
                            drawArc(background, 90f, 180f, false, origin, bounds, style = Stroke(42.dp.toPx(), cap = StrokeCap.Round))
                        }
                        if (listMode) {
                            Column(Modifier.align(Alignment.CenterStart).width((width - 65.dp).coerceAtLeast(1.dp))
                                .fillMaxHeight().verticalScroll(rememberScrollState())
                                .background(background, RoundedCornerShape(20.dp))) {
                                items.forEach { item ->
                                    Row(Modifier.fillMaxWidth().height(48.dp).clickable {
                                        finishAction(); item.action()
                                    }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(item.icon, null, Modifier.size(20.dp), tint = scheme.onSurfaceVariant)
                                        Spacer(Modifier.width(10.dp))
                                        Text(item.label, maxLines = 1, color = scheme.onSurface, fontSize = 13.sp)
                                    }
                                }
                            }
                        } else items.forEachIndexed { index, item ->
                            val angle = Math.toRadians(-70.0 + 140.0 * index / (items.size - 1))
                            val x = width.value - radius * cos(angle).toFloat()
                            val y = height.value / 2f + radius * sin(angle).toFloat()
                            val itemWidth = if (showLabels) 112f else 40f
                            Row(Modifier.offset((x - itemWidth + 20f).dp, (y - 20f).dp)
                                .width(itemWidth.dp).height(40.dp).clip(RoundedCornerShape(20.dp))
                                .clickable { finishAction(); item.action() }
                                .semantics { contentDescription = item.label }, verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.End) {
                                if (showLabels) Text(item.label, fontSize = 12.sp, maxLines = 1,
                                    fontWeight = FontWeight.Medium, color = scheme.onSurface)
                                Spacer(Modifier.width(4.dp))
                                Box(Modifier.size(34.dp).border(1.dp, scheme.outlineVariant, CircleShape)
                                    .background(scheme.surfaceContainerLow, CircleShape), contentAlignment = Alignment.Center) {
                                    Icon(item.icon, null, Modifier.size(19.dp), tint = scheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.width(8.dp))
                            }
                        }
                        IconButton(onClick = {
                            state.quickWheelPinned = !state.quickWheelPinned
                            prefs.edit().putBoolean("quick_wheel_pinned", state.quickWheelPinned).apply()
                        }, modifier = Modifier.align(Alignment.TopEnd).size(42.dp).systemGestureExclusion()
                            .background(if (state.quickWheelPinned) scheme.primary else scheme.surfaceContainerHigh, CircleShape)) {
                            Icon(Icons.Rounded.PushPin, if (state.quickWheelPinned) "取消固定快捷转盘" else "固定快捷转盘",
                                tint = if (state.quickWheelPinned) scheme.onPrimary else scheme.onSurfaceVariant)
                        }
                        Box(Modifier.align(Alignment.BottomEnd)) {
                            IconButton(onClick = { state.quickWheelSettings = !state.quickWheelSettings },
                                modifier = Modifier.size(42.dp).systemGestureExclusion().background(scheme.surfaceContainerHigh, CircleShape)) {
                                Icon(Icons.Rounded.Settings, "快捷转盘设置", tint = scheme.onSurfaceVariant)
                            }
                            DropdownMenu(expanded = state.quickWheelSettings, onDismissRequest = { state.quickWheelSettings = false }) {
                                DropdownMenuItem(text = { Text(if (labels) "隐藏文字标签" else "显示文字标签") },
                                    onClick = {
                                        labels = !labels
                                        prefs.edit().putBoolean("quick_wheel_labels", labels).apply()
                                        state.quickWheelSettings = false
                                    })
                            }
                        }
                    }
                }
            }
            Surface(modifier = Modifier.align(Alignment.CenterEnd)
                .offset(x = if (state.quickWheelExpanded) 20.dp else 0.dp)
                .size(if (state.quickWheelExpanded) 76.dp else 46.dp).systemGestureExclusion()
                .clip(CircleShape).clickable {
                    if (state.quickWheelExpanded && state.quickWheelPinned) {
                        state.quickWheelPinned = false
                        prefs.edit().putBoolean("quick_wheel_pinned", false).apply()
                    }
                    state.quickWheelSettings = false
                    state.quickWheelExpanded = !state.quickWheelExpanded
                }, shape = CircleShape, color = scheme.surfaceContainerLow, shadowElevation = 4.dp) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (state.quickWheelExpanded) Icons.Rounded.RemoveCircleOutline else Icons.Rounded.AddCircleOutline,
                        if (state.quickWheelExpanded) "收起快捷转盘" else "展开快捷转盘", tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
}
