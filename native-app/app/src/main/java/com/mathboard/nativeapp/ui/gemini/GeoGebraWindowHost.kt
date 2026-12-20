package com.mathboard.nativeapp.ui.gemini

import com.mathboard.nativeapp.ui.gemini.MediaWindowState as GeminiWorkspaceState
import android.view.ViewGroup
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LibraryBooks
import androidx.compose.material.icons.rounded.Minimize
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureInPictureAlt
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import kotlin.math.roundToInt

/**
 * Gemini-style Multi-Mode Popup Window Host for Offline GeoGebra 5.4.
 * Matches Orca AI's exact window UX:
 * - FLOATING: Samsung One UI draggable popup + bottom-right resize grip
 * - DOCKED_RIGHT: Right-docked split panel with left-edge drag divider
 * - MINIMIZED: Draggable circular floating bubble (preserves GeoGebra state!)
 * - FULLSCREEN: Full-screen geometry workspace
 * Touches outside the window pass directly through to MathBoardCanvasView underneath.
 */
@Composable
fun GeoGebraWindowHost(
    state: GeminiWorkspaceState,
    controller: GeoGebraSidebarController
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val saved = remember {
        WindowLayoutStore.load(
            context = context,
            key = "geogebra",
            defaultMode = AiWindowMode.FLOATING,
            defaultDockedW = 520f,
            defaultFloatW = 560f,
            defaultFloatH = 520f
        )
    }
    var dockedWidthDp by remember { mutableFloatStateOf(saved.dockedWidthDp) }
    var floatingWidthDp by remember { mutableFloatStateOf(saved.floatingWidthDp) }
    var floatingHeightDp by remember { mutableFloatStateOf(saved.floatingHeightDp) }
    var floatingOffsetX by remember { mutableFloatStateOf(saved.floatingOffsetX) }
    var floatingOffsetY by remember { mutableFloatStateOf(saved.floatingOffsetY) }
    var bubbleOffsetX by remember { mutableFloatStateOf(saved.bubbleOffsetX) }
    var bubbleOffsetY by remember { mutableFloatStateOf(saved.bubbleOffsetY) }
    var lastExpandedMode by remember {
        mutableStateOf(if (saved.mode == AiWindowMode.MINIMIZED) AiWindowMode.FLOATING else saved.mode)
    }

    LaunchedEffect(Unit) {
        if (saved.mode != AiWindowMode.MINIMIZED) {
            state.geoGebraWindowMode = saved.mode
        }
    }

    fun persistBounds() {
        WindowLayoutStore.save(
            context = context,
            key = "geogebra",
            mode = state.geoGebraWindowMode,
            dockedWidthDp = dockedWidthDp,
            floatingWidthDp = floatingWidthDp,
            floatingHeightDp = floatingHeightDp,
            floatingOffsetX = floatingOffsetX,
            floatingOffsetY = floatingOffsetY,
            bubbleOffsetX = bubbleOffsetX,
            bubbleOffsetY = bubbleOffsetY
        )
    }

    DisposableEffect(Unit) {
        onDispose { state.geoBounds = null; persistBounds() }
    }

    var showTemplatesDialog by remember { mutableStateOf(false) }
    var showModeDialog by remember { mutableStateOf(false) }
    var showSaveTemplateDialog by remember { mutableStateOf(false) }

    val handleModeChange: (AiWindowMode) -> Unit = { newMode ->
        if (state.geoGebraWindowMode != AiWindowMode.MINIMIZED) {
            lastExpandedMode = state.geoGebraWindowMode
        }
        state.geoGebraWindowMode = newMode
        persistBounds()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }

        when (state.geoGebraWindowMode) {
            AiWindowMode.DOCKED_RIGHT -> {
                val maxAllowedDockDp = (maxWidth.value * 0.72f).coerceAtLeast(380f)
                val panelWidth = dockedWidthDp.coerceIn(360f, maxAllowedDockDp).dp

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .imePadding()
                        .padding(top = 62.dp, bottom = 84.dp, end = 12.dp)
                        .width(panelWidth)
                        .fillMaxHeight()
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        shadowElevation = 16.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { state.geoBounds = it.boundsInRoot() }
                            .geminiAuroraBorder(active = true, cornerRadius = 24.dp, strokeWidth = 1.4.dp)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        GeoGebraWindowContent(
                            state = state,
                            controller = controller,
                            windowMode = AiWindowMode.DOCKED_RIGHT,
                            onChangeWindowMode = handleModeChange,
                            onShowTemplates = { showTemplatesDialog = true },
                            onShowModes = { showModeDialog = true },
                            onShowSaveTemplate = { showSaveTemplateDialog = true },
                            onClose = { state.geoGebraOpen = false }
                        )
                    }

                    // Left-edge drag divider to resize Right-Docked width
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(16.dp)
                            .height(72.dp)
                            .pointerInput(maxAllowedDockDp) {
                                detectDragGestures(onDragEnd = { persistBounds() }) { change, dragAmount ->
                                    change.consume()
                                    val deltaDp = dragAmount.x / density.density
                                    dockedWidthDp = (dockedWidthDp - deltaDp).coerceIn(360f, maxAllowedDockDp)
                                }
                            },
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(start = 3.dp)
                                .width(4.dp)
                                .height(42.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f))
                        )
                    }
                }
            }

            AiWindowMode.FLOATING -> {
                val maxWinW = (maxWidth.value - 24f).coerceAtLeast(360f)
                val maxWinH = (maxHeight.value - 64f).coerceAtLeast(360f)
                val curW = floatingWidthDp.coerceIn(360f, maxWinW)
                val curH = floatingHeightDp.coerceIn(360f, maxWinH)
                val curWpx = with(density) { curW.dp.toPx() }
                val curHpx = with(density) { curH.dp.toPx() }

                val initX = ((maxWpx - curWpx) / 2f).coerceAtLeast(12f)
                val initY = with(density) { 80.dp.toPx() }.coerceAtMost((maxHpx - curHpx - 16f).coerceAtLeast(16f))
                if (floatingOffsetX < 0f) floatingOffsetX = initX
                if (floatingOffsetY < 0f) floatingOffsetY = initY

                val clampedX = floatingOffsetX.coerceIn(8f, (maxWpx - curWpx - 8f).coerceAtLeast(8f))
                val clampedY = floatingOffsetY.coerceIn(28f, (maxHpx - curHpx - 16f).coerceAtLeast(28f))

                val dragModifier = Modifier.pointerInput(maxWpx, maxHpx, curWpx, curHpx) {
                    detectDragGestures(onDragEnd = { persistBounds() }) { change, dragAmount ->
                        change.consume()
                        floatingOffsetX = (floatingOffsetX + dragAmount.x)
                            .coerceIn(8f, (maxWpx - curWpx - 8f).coerceAtLeast(8f))
                        floatingOffsetY = (floatingOffsetY + dragAmount.y)
                            .coerceIn(28f, (maxHpx - curHpx - 16f).coerceAtLeast(28f))
                    }
                }

                Box(
                    modifier = Modifier
                        .offset { IntOffset(clampedX.roundToInt(), clampedY.roundToInt()) }
                        .size(width = curW.dp, height = curH.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 8.dp,
                        shadowElevation = 22.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { state.geoBounds = it.boundsInRoot() }
                            .geminiAuroraBorder(active = true, cornerRadius = 24.dp, strokeWidth = 1.6.dp)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        GeoGebraWindowContent(
                            state = state,
                            controller = controller,
                            windowMode = AiWindowMode.FLOATING,
                            onChangeWindowMode = handleModeChange,
                            dragHandleModifier = dragModifier,
                            onShowTemplates = { showTemplatesDialog = true },
                            onShowModes = { showModeDialog = true },
                            onShowSaveTemplate = { showSaveTemplateDialog = true },
                            onClose = { state.geoGebraOpen = false }
                        )
                    }

                    // Samsung-style bottom-right corner resize grip
                    val gripColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(32.dp)
                            .pointerInput(maxWinW, maxWinH) {
                                detectDragGestures(onDragEnd = { persistBounds() }) { change, dragAmount ->
                                    change.consume()
                                    floatingWidthDp = (floatingWidthDp + dragAmount.x / density.density)
                                        .coerceIn(360f, maxWinW)
                                    floatingHeightDp = (floatingHeightDp + dragAmount.y / density.density)
                                        .coerceIn(360f, maxWinH)
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                            val w = size.width
                            val h = size.height
                            drawLine(gripColor, Offset(w * 0.25f, h), Offset(w, h * 0.25f), 3.2f, StrokeCap.Round)
                            drawLine(gripColor, Offset(w * 0.62f, h), Offset(w, h * 0.62f), 3.2f, StrokeCap.Round)
                        }
                    }
                }
            }

            AiWindowMode.MINIMIZED -> {
                val bubbleSizeDp = 58.dp
                val bubblePx = with(density) { bubbleSizeDp.toPx() }
                if (bubbleOffsetX < 0f) {
                    bubbleOffsetX = (maxWpx - bubblePx - with(density) { 18.dp.toPx() }).coerceAtLeast(16f)
                }
                if (bubbleOffsetY < 0f) {
                    bubbleOffsetY = (maxHpx * 0.50f).coerceIn(80f, (maxHpx - bubblePx - 100f).coerceAtLeast(80f))
                }
                val bx = bubbleOffsetX.coerceIn(10f, (maxWpx - bubblePx - 10f).coerceAtLeast(10f))
                val by = bubbleOffsetY.coerceIn(48f, (maxHpx - bubblePx - 48f).coerceAtLeast(48f))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 8.dp,
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .offset { IntOffset(bx.roundToInt(), by.roundToInt()) }
                        .size(bubbleSizeDp)
                        .geminiAuroraBorder(active = true, cornerRadius = 29.dp, strokeWidth = 2.dp)
                        .pointerInput(maxWpx, maxHpx) {
                            detectDragGestures(onDragEnd = { persistBounds() }) { change, dragAmount ->
                                change.consume()
                                bubbleOffsetX = (bubbleOffsetX + dragAmount.x)
                                    .coerceIn(10f, (maxWpx - bubblePx - 10f).coerceAtLeast(10f))
                                bubbleOffsetY = (bubbleOffsetY + dragAmount.y)
                                    .coerceIn(48f, (maxHpx - bubblePx - 48f).coerceAtLeast(48f))
                            }
                        }
                        .clickable {
                            state.geoGebraWindowMode = if (lastExpandedMode == AiWindowMode.MINIMIZED) {
                                AiWindowMode.FLOATING
                            } else {
                                lastExpandedMode
                            }
                            persistBounds()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.ShowChart,
                            contentDescription = "展开 GeoGebra",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }

            AiWindowMode.FULLSCREEN -> {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    GeoGebraWindowContent(
                        state = state,
                        controller = controller,
                        windowMode = AiWindowMode.FULLSCREEN,
                        onChangeWindowMode = handleModeChange,
                        onShowTemplates = { showTemplatesDialog = true },
                        onShowModes = { showModeDialog = true },
                        onShowSaveTemplate = { showSaveTemplateDialog = true },
                        onClose = { state.geoGebraOpen = false }
                    )
                }
            }
        }
    }

    if (showModeDialog) {
        GeoGebraModeDialog(
            controller = controller,
            currentMode = state.geoGebraMode,
            onDismiss = { showModeDialog = false }
        )
    }
    if (showTemplatesDialog) {
        GeoGebraTemplatesDialog(
            controller = controller,
            onDismiss = { showTemplatesDialog = false }
        )
    }
    if (showSaveTemplateDialog) {
        GeoGebraSaveTemplateDialog(
            onSave = { name ->
                controller.saveCustomTemplate(name)
                showSaveTemplateDialog = false
            },
            onDismiss = { showSaveTemplateDialog = false }
        )
    }
}

@Composable
private fun GeoGebraWindowContent(
    state: GeminiWorkspaceState,
    controller: GeoGebraSidebarController,
    windowMode: AiWindowMode,
    onChangeWindowMode: (AiWindowMode) -> Unit,
    dragHandleModifier: Modifier = Modifier,
    onShowTemplates: () -> Unit,
    onShowModes: () -> Unit,
    onShowSaveTemplate: () -> Unit,
    onClose: () -> Unit
) {
    val modeLabel = when (state.geoGebraMode) {
        "geometry" -> "平几"
        "3d" -> "3D"
        "classic" -> "经典"
        else -> "函数"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // 1. Gemini-style Window Header (Draggable in FLOATING mode)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .then(dragHandleModifier)
        ) {
            if (windowMode == AiWindowMode.FLOATING) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .width(38.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f))
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    Icons.Rounded.ShowChart,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "GeoGebra",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.width(6.dp))
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.clip(CircleShape).clickable { onShowModes() }
                ) {
                    Text(
                        text = modeLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
                Spacer(Modifier.weight(1f))

                // Window mode buttons matching Orca AI
                IconButton(
                    onClick = {
                        onChangeWindowMode(
                            if (windowMode == AiWindowMode.FLOATING) AiWindowMode.DOCKED_RIGHT else AiWindowMode.FLOATING
                        )
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        if (windowMode == AiWindowMode.FLOATING) Icons.Rounded.ViewSidebar else Icons.Rounded.PictureInPictureAlt,
                        contentDescription = if (windowMode == AiWindowMode.FLOATING) "右侧停靠" else "悬浮小窗",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = { onChangeWindowMode(AiWindowMode.MINIMIZED) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(Icons.Rounded.Minimize, contentDescription = "最小化", modifier = Modifier.size(18.dp))
                }
                IconButton(
                    onClick = {
                        onChangeWindowMode(
                            if (windowMode == AiWindowMode.FULLSCREEN) AiWindowMode.FLOATING else AiWindowMode.FULLSCREEN
                        )
                    },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        if (windowMode == AiWindowMode.FULLSCREEN) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (windowMode == AiWindowMode.FULLSCREEN) "退出全屏" else "全屏",
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭", modifier = Modifier.size(18.dp))
                }
            }
        }

        // 2. Clean Material 3 Action Pill Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GeoActionChip(Icons.Rounded.AddPhotoAlternate, "插入画布", primary = true) {
                controller.exportPngToCanvas()
            }
            controller.editing.value?.let { card ->
                Text(card.title.take(20), maxLines = 1)
                GeoActionChip(Icons.Rounded.BookmarkAdd, "保存回卡片", primary = true) { controller.cardRequest(true) }
                GeoActionChip(Icons.Rounded.Close, "退出编辑") { controller.exitCard() }
            }
            GeoActionChip(Icons.Rounded.AddPhotoAlternate, "插入 GGB 卡片") { controller.cardRequest(false) }
            GeoActionChip(Icons.Rounded.LibraryBooks, "模板库") { onShowTemplates() }
            GeoActionChip(Icons.Rounded.Layers, "模式") { onShowModes() }
            GeoActionChip(Icons.Rounded.BookmarkAdd, "存为模板") { onShowSaveTemplate() }
            GeoActionChip(Icons.Rounded.UploadFile, "导入.ggb") { controller.requestImportGgb() }
            GeoActionChip(Icons.Rounded.Download, "导出.ggb") { controller.exportGgb() }
            GeoActionChip(Icons.Rounded.Tune, "原生几何") { controller.openNativeGeoFallback() }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

        // 3. Persistent Offline GeoGebra 5.4 WebView (Zero reload on mode switch!)
        AndroidView(
            factory = { controller.getOrCreateWebView() },
            update = { wv ->
                if (wv.layoutParams == null) {
                    wv.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        )
    }
}

@Composable
private fun GeoActionChip(
    icon: ImageVector,
    label: String,
    primary: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                fontSize = 12.sp,
                fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Medium,
                color = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun GeoGebraModeDialog(
    controller: GeoGebraSidebarController,
    currentMode: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("切换离线 GeoGebra 模式", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                controller.modes.forEach { (key, title, desc) ->
                    val selected = key == currentMode
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                controller.setMode(key)
                                onDismiss()
                            }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            Text(desc, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun GeoGebraTemplatesDialog(
    controller: GeoGebraSidebarController,
    onDismiss: () -> Unit
) {
    var refreshTick by remember { mutableIntStateOf(0) }
    val customTemplates = remember(refreshTick) { controller.loadCustomTemplates() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("GeoGebra 教学模板库", fontWeight = FontWeight.SemiBold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (customTemplates.isNotEmpty()) {
                    Text("我的自建模板（${customTemplates.size}）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    customTemplates.forEach { tpl ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    controller.loadCustomTemplate(tpl)
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(tpl.name, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                                    Text("模式：${tpl.mode}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = {
                                        controller.deleteCustomTemplate(tpl.id)
                                        refreshTick++
                                    },
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除模板", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }

                Text("内置高频教学模板（${controller.builtinTemplates.size}）", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                controller.builtinTemplates.forEach { tpl ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                controller.loadBuiltinTemplate(tpl)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tpl.name, fontWeight = FontWeight.Medium, fontSize = 13.5.sp)
                                Text("模式：${tpl.mode}", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text(
                                    tpl.category,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
private fun GeoGebraSaveTemplateDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("保存为本地模板", fontWeight = FontWeight.SemiBold) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("例如：圆锥曲线切线动态模板") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(enabled = name.isNotBlank(), onClick = { onSave(name.trim()) }) {
                Text("保存模板")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
