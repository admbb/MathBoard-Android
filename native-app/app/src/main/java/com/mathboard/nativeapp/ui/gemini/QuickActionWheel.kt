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
import androidx.compose.ui.draw.rotate
import androidx.compose.material.icons.outlined.PushPin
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
        QuickItem("绘图", Icons.Rounded.Timeline) { state.graphToEdit = null; state.activeSheet = WorkspaceSheet.RUST_CALC },
        QuickItem("几何", Icons.Rounded.Architecture) { actions.onToggleGeoGebra() },
        QuickItem("视频", Icons.Rounded.Videocam) { state.activeSheet = WorkspaceSheet.VIDEO_INSERT },
        QuickItem("转式", Icons.Rounded.EditNote) { selectInk { actions.onRunOcr() } },
        QuickItem("转字", Icons.Rounded.TextFields) { selectInk { actions.onConvertHandwritingToText() } },
        QuickItem("AI", Icons.Rounded.AutoAwesome) {
            state.aiInitialIncludeCanvas = false
            if (state.aiWindowMode == AiWindowMode.MINIMIZED) state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
            state.showGeminiAi = true
        }
    )
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxSize().navigationBarsPadding()) {
        val height = minOf(416.dp, (maxHeight - 140.dp).coerceAtLeast(1.dp))
        val listMode = WheelLayout.quickNeedsList(height.value)
        val width = minOf(maxWidth, if (showLabels || listMode) 310.dp else 230.dp)
        val radius = height.value / 2f - 22f
        Box(Modifier.align(Alignment.CenterEnd).offset(y = 20.dp).width(width).height(height)) {
            Crossfade(targetState = state.quickWheelExpanded && !state.desk.expanded, modifier = Modifier.fillMaxSize(), label = "quick actions") { expanded ->
                if (expanded) {
                    Box(Modifier.fillMaxSize()) {
                        val background = scheme.surfaceContainerLow.copy(alpha = .96f)
                        val outline = scheme.outlineVariant
                        if (!listMode) Canvas(Modifier.fillMaxSize()) {
                            val r = size.height / 2 - 22.dp.toPx()
                            val bounds = Size(r * 2, r * 2)
                            val origin = Offset(size.width - r, size.height / 2 - r)
                            drawArc(background, 90f, 180f, true, origin, bounds)
                            drawArc(outline, 90f, 180f, false, origin, bounds, style = Stroke(1.dp.toPx()))
                            val inner = r * .60f
                            val innerBounds = Size(inner * 2, inner * 2)
                            val innerOrigin = Offset(size.width - inner, size.height / 2 - inner)
                            drawArc(scheme.surface.copy(alpha = .97f), 90f, 180f, true, innerOrigin, innerBounds)
                            drawArc(outline.copy(alpha = .55f), 90f, 180f, false, innerOrigin, innerBounds, style = Stroke(1.dp.toPx()))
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
                            val angle = Math.toRadians(if (index < 5) -62.0 + 31.0 * index else -52.0 + 52.0 * (index - 5))
                            val itemRadius = if (index < 5) radius * .80f else radius * .43f
                            val x = width.value - itemRadius * cos(angle).toFloat()
                            val y = height.value / 2f + itemRadius * sin(angle).toFloat()
                            Column(Modifier.offset((x - 24f).dp, (y - 24f).dp)
                                .size(48.dp).clip(RoundedCornerShape(12.dp))
                                .clickable { finishAction(); item.action() }
                                .semantics { contentDescription = item.label }, horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center) {
                                val tint = if(state.isDarkUi) scheme.onSurface else when(index) {
                                    0,4 -> Color(0xff39425e)
                                    in 1..3 -> Color(0xff384171)
                                    else -> Color(0xff523c72)
                                }
                                if(index==2) Text("ƒx", fontSize=19.sp,lineHeight=21.sp,color=tint)
                                else Icon(item.icon, null, Modifier.size(23.dp), tint = tint)
                                if (labels) Text(item.label, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1,
                                    fontWeight = FontWeight.Medium, color = scheme.onSurface)
                            }
                        }
                        Box(Modifier.align(Alignment.TopEnd).padding(top = if(listMode) 0.dp else 34.dp, end=8.dp)
                            .size(30.dp).systemGestureExclusion().clip(CircleShape)
                            .background(if(state.quickWheelPinned) Color(0xff4271c7) else scheme.surfaceContainerHigh).clickable {
                            state.quickWheelPinned = !state.quickWheelPinned
                            if (!state.quickWheelPinned) state.quickWheelExpanded = false
                            prefs.edit().putBoolean("quick_wheel_pinned", state.quickWheelPinned).apply()
                        },contentAlignment=Alignment.Center) {
                            Icon(if(state.quickWheelPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                if(state.quickWheelPinned) "取消固定快捷转盘" else "固定快捷转盘",
                                Modifier.size(17.dp).rotate(if(state.quickWheelPinned) 0f else 45f),
                                tint=if(state.quickWheelPinned) Color.White else scheme.onSurfaceVariant)
                        }
                        Box(Modifier.align(Alignment.BottomEnd).padding(bottom = if (listMode) 0.dp else 34.dp, end = 8.dp)) {
                            Box(Modifier.size(30.dp).systemGestureExclusion().clip(CircleShape)
                                .background(scheme.surface).clickable { state.quickWheelSettings = !state.quickWheelSettings },
                                contentAlignment=Alignment.Center) {
                                Icon(Icons.Rounded.Settings,"快捷转盘设置",Modifier.size(17.dp),tint=scheme.onSurfaceVariant)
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
                .size(if (state.quickWheelExpanded && !state.desk.expanded) 36.dp else 46.dp).systemGestureExclusion()
                .clip(CircleShape).clickable {
                    if (state.desk.expanded) {
                        state.desk.retract()
                        state.quickWheelExpanded = true
                        return@clickable
                    }
                    if (state.quickWheelExpanded && state.quickWheelPinned) {
                        state.quickWheelPinned = false
                        prefs.edit().putBoolean("quick_wheel_pinned", false).apply()
                    }
                    state.quickWheelSettings = false
                    state.quickWheelExpanded = !state.quickWheelExpanded
                }, shape = CircleShape, color = scheme.primaryContainer, shadowElevation = 2.dp) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(if (state.quickWheelExpanded && !state.desk.expanded) Icons.Rounded.ChevronRight else Icons.Rounded.ChevronLeft,
                        if (state.quickWheelExpanded && !state.desk.expanded) "收起快捷转盘" else "展开快捷转盘", tint = scheme.onSurfaceVariant)
                }
            }
        }
    }
}
