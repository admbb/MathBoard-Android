package com.mathboard.nativeapp.ui.gemini

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.OfflineOcrRouter
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GeminiWorkspaceOverlay(
    state: GeminiWorkspaceState,
    orcaClient: OrcaAiClient,
    orcaLanClient: OrcaLanRpcClient,
    ocrClient: OnlineOcrClient,
    localOcrEngine: OfflineOcrRouter,
    lanSyncClient: LanSyncClient,
    geoGebraController: GeoGebraSidebarController,
    actions: GeminiWorkspaceActions
) {
    val updateContext = LocalContext.current
    LaunchedEffect(Unit) {
        val update = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { AppUpdates.check(updateContext) }.getOrNull()
        }
        val installed = updateContext.packageManager.getPackageInfo(updateContext.packageName, 0).longVersionCode
        if (update != null && update.code > installed) {
            android.widget.Toast.makeText(updateContext, "发现新版本 ${update.name}，请在设置中更新", android.widget.Toast.LENGTH_LONG).show()
        }
    }
    GeminiComposeTheme(darkTheme = state.isDarkUi) {
        val isAiFullscreen = state.courseFullscreen || (state.showGeminiAi && state.aiWindowMode == AiWindowMode.FULLSCREEN) ||
            (state.geoGebraOpen && state.geoGebraWindowMode == AiWindowMode.FULLSCREEN) ||
            (state.activeVideoCard != null && state.videoWindowMode == AiWindowMode.FULLSCREEN)
        val config = androidx.compose.ui.platform.LocalConfiguration.current
        val wideInsert = config.screenWidthDp >= 720 && config.screenWidthDp > config.screenHeightDp
        androidx.compose.runtime.SideEffect { state.insertWide = wideInsert }
        androidx.compose.runtime.LaunchedEffect(wideInsert) {
            if (!wideInsert && state.insertOpen) { state.insertOpen = false; state.activeSheet = WorkspaceSheet.INSERT_HUB }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            val comparison = state.compare
            state.compareTick
            val locked = comparison?.let { if (it.active.ordinal == 0) it.left.readOnly else it.right.readOnly } == true
            if (comparison != null) {
                androidx.activity.compose.BackHandler(enabled = !state.geoGebraOpen && state.activeSheet == null) { actions.toggleCompare() }
                Row(Modifier.fillMaxSize()) {
                    repeat(2) { i ->
                        Box(Modifier.weight(if(i==0)state.desk.fraction else 1f-state.desk.fraction).fillMaxHeight().border(if (i == comparison.active.ordinal) 2.dp else 1.dp,
                            if (i == comparison.active.ordinal) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
                    }
                }
            }
            (actions as? com.mathboard.nativeapp.MainActivity)?.let { TapeControls(it) }
            if (comparison != null) CompareDivider(state.comparisonDesk)
            // 1. Top Floating Gemini Chrome Bar (stays visible while Orca AI is Right-Docked / Floating / Minimized!)
            AnimatedVisibility(
                visible = !state.focusMode && !isAiFullscreen,
                enter = fadeIn() + slideInVertically { -it / 2 },
                exit = fadeOut() + slideOutVertically { -it / 2 },
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .then(if (state.hideStatusBar) Modifier else Modifier.statusBarsPadding())
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (comparison == null) GeminiTopBar(state = state, actions = actions)
                else CompareHeader(comparison, actions, state.compareTick,state.comparisonDesk)
            }

            // 2. Focus Mode Exit Pill
            AnimatedVisibility(
                visible = state.focusMode && !isAiFullscreen,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(14.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = GeminiTokens.FrameBorder,
                    tonalElevation = 4.dp,
                    shadowElevation = 4.dp,
                    modifier = Modifier.clip(CircleShape).clickable { actions.onToggleFocusMode() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.FullscreenExit, contentDescription = "退出专注", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("退出专注", fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            LaunchedEffect(state.activeSheet, state.focusMode, isAiFullscreen, state.showBookshelfDrawer) {
                if (state.activeSheet != null || state.focusMode || isAiFullscreen || state.showBookshelfDrawer)
                    state.activeToolSettingsTarget = null
            }

            // 3. Selection Floating Action Pill (Move/Resize hint + Zoom In/Out + AI + GeoGebra + Delete)
            AnimatedVisibility(
                visible = state.hasSelection && state.activeToolSettingsTarget == null && !state.focusMode && !isAiFullscreen,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 86.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = GeminiTokens.FrameBorder,
                    shadowElevation = GeminiTokens.WindowElevation
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (comparison != null) Button(onClick = { actions.copyAcross(false) }) {
                            Text(if (comparison.active.ordinal == 0) "复制到右侧 →" else "← 复制到左侧")
                        }
                        if (locked) return@Row
                        if (state.selectedCardType == "graph") {
                            TextButton(onClick = actions::onEditGraph) {
                                Text("编辑函数图像", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        } else if (state.selectedCardType == "video") {
                            TextButton(
                                onClick = { actions.onPlaySelectedVideo() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                            ) {
                                Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("播放视频", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(
                                onClick = { actions.onReplaceSelectedVideoCover() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("换封面", fontSize = 12.5.sp)
                            }
                        } else if (state.selectedCardType == "formula" || state.selectedCardType == "text") {
                            TextButton(
                                onClick = { actions.onEditSelectedCard() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                            ) {
                                Text(if (state.selectedCardType == "formula") "编辑公式" else "编辑文本", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                        } else if (state.selectedCardType == "stroke") {
                            TextButton(
                                onClick = { actions.onConvertHandwritingToText() },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                            ) {
                                Text("手写转文字", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                            }
                            TextButton(
                                onClick = { actions.onRunOcr() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("转公式", fontSize = 12.5.sp)
                            }
                            TextButton(onClick = actions::onCalculateInk) { Text("送入计算器", fontSize = 12.5.sp) }
                        }
                        if(!locked) TextButton(onClick={ (actions as? com.mathboard.nativeapp.MainActivity)?.canvasView?.maskSelection() }) { Text("加胶带遮罩") }
                        LibraryEntry(state,actions,true) { launch ->
                            TextButton(onClick=launch) { Text("存为我的元件") }
                        }
                        IconButton(onClick = { actions.onDuplicateSelection() }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = "复制", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { actions.onScaleSelection(1.16f) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = "放大", modifier = Modifier.size(19.dp))
                        }
                        IconButton(onClick = { actions.onScaleSelection(0.86f) }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.ZoomOut, contentDescription = "缩小", modifier = Modifier.size(19.dp))
                        }
                        TextButton(
                            onClick = {
                                state.aiInitialIncludeCanvas = true
                                if (state.aiWindowMode == AiWindowMode.MINIMIZED) {
                                    state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
                                }
                                state.showGeminiAi = true
                            },
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            GeminiSparkleIcon(size = 15.dp)
                            Spacer(Modifier.width(4.dp))
                            Text("AI 解答", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                        }
                        if (state.selectedCardType == "formula") {
                            TextButton(
                                onClick = { actions.onSendSelectionToGeoGebra() },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                Text("发到 GGB", fontSize = 12.5.sp)
                            }
                        }
                        IconButton(onClick = { actions.onDeleteSelection() }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "删除", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(19.dp))
                        }
                    }
                }
            }

            if (!state.focusMode && !isAiFullscreen) {
                if (!locked) {
                    CanvasToolDock(state, actions)
                    QuickActionWheel(state, actions)
                }
                DeskOverlay(state, actions)
                if (!locked) BrushWheel(state, actions)
            }

            androidx.compose.animation.AnimatedVisibility(
                    visible = wideInsert && state.insertOpen && state.activeSheet == null && !isAiFullscreen && !state.focusMode,
                    enter = slideInHorizontally { it } + fadeIn(),
                    exit = slideOutHorizontally { it } + fadeOut(),
                    modifier = Modifier.align(Alignment.CenterEnd).statusBarsPadding().navigationBarsPadding()
                        .padding(top = 64.dp, bottom = 10.dp, end = 10.dp).fillMaxHeight().width(360.dp)
                        .onGloballyPositioned { state.insertBounds = it.boundsInRoot() }
                ) { InsertHubSheet(state, actions, true) }
            androidx.compose.runtime.DisposableEffect(wideInsert, state.insertOpen) {
                onDispose { state.insertBounds = null }
            }

            val currentSheet = state.activeSheet
            val sideSheet = wideInsert && currentSheet != null && currentSheet != WorkspaceSheet.BOOKSHELF && currentSheet != WorkspaceSheet.INSERT_HUB
            @Composable
            fun sheetContent(sheet: WorkspaceSheet) {
                when (sheet) {
                    WorkspaceSheet.NOTEBOOK -> NotebookSettings(state, actions)
                    WorkspaceSheet.INSERT_HUB -> InsertHubSheet(state, actions, false)
                    WorkspaceSheet.BRUSH_PAPER -> BrushPaperSheet(state, actions)
                    WorkspaceSheet.FORMULA_EDITOR -> FormulaEditorSheet(state, actions)
                    WorkspaceSheet.RUST_CALC -> RustCalcSheet(state, actions, embedded = sideSheet)
                    WorkspaceSheet.CALCULATOR -> Unit // Routed to the non-modal window in the state setter.
                    WorkspaceSheet.VIDEO_INSERT -> VideoInsertSheet(state, actions)
                    WorkspaceSheet.BOOKSHELF -> BookshelfSheet(state, actions)
                    WorkspaceSheet.PAGE_NAV -> PageNavSheet(state, actions)
                    WorkspaceSheet.MORE_HUB -> MoreHubSheet(state, actions)
                    WorkspaceSheet.RENAME_DOC -> RenameDocSheet(state, actions)
                    WorkspaceSheet.LAN_SYNC -> LanSyncSheet(
                        state.room, lanSyncClient::getServerUrl,
                        { lanSyncClient.saveServerUrl(it); state.activeSheet = null },
                        actions::onSyncPush, actions::onSyncPull, showTitle = !wideInsert
                    )
                    WorkspaceSheet.SETTINGS -> SettingsSheet(state, ocrClient, localOcrEngine, orcaLanClient, actions)
                    WorkspaceSheet.TEXT_INSERT -> TextInsertSheet(state, actions)
                    WorkspaceSheet.OCR_RESULT -> OcrResultSheet(
                        state.ocrResultLatex, state.ocrResultIsText, { state.ocrResultLatex = it },
                        { target, text, formula -> routeOcr(state, actions, localOcrEngine, target, text, formula) },
                        localOcrEngine, showTitle = !wideInsert
                    )
                }
            }
            if (sideSheet && !isAiFullscreen && !state.focusMode && currentSheet != null) {
                Surface(
                    modifier = Modifier.align(if (currentSheet == WorkspaceSheet.RENAME_DOC) Alignment.CenterStart else Alignment.CenterEnd)
                        .statusBarsPadding().navigationBarsPadding()
                        .imePadding().padding(top = 64.dp, bottom = 10.dp,
                            start = if (currentSheet == WorkspaceSheet.RENAME_DOC) 10.dp else 0.dp,
                            end = if (currentSheet == WorkspaceSheet.RENAME_DOC) 0.dp else 10.dp)
                        .fillMaxHeight().width(if (currentSheet == WorkspaceSheet.RUST_CALC) 520.dp else (config.screenWidthDp - 1060).coerceIn(380, 420).dp)
                        .onGloballyPositioned { state.sideSheetBounds = it.boundsInRoot() },
                    shape = GeminiTokens.SheetShape, border = GeminiTokens.FrameBorder, color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 8.dp
                ) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.insertOpen) {
                                IconButton({ state.activeSheet = null }, Modifier.size(38.dp)) {
                                    Icon(Icons.Rounded.ChevronLeft, "返回插入")
                                }
                            }
                            val title = when (currentSheet) {
                                WorkspaceSheet.NOTEBOOK -> "A4 笔记本设置"
                                WorkspaceSheet.BRUSH_PAPER -> "纸张与常用色"
                                WorkspaceSheet.FORMULA_EDITOR -> "LaTeX 公式编辑器"
                                WorkspaceSheet.RUST_CALC -> "函数图像"
                                WorkspaceSheet.VIDEO_INSERT -> "插入视频笔记卡片"
                                WorkspaceSheet.PAGE_NAV -> "页面导览"
                                WorkspaceSheet.MORE_HUB -> "导出、同步与偏好"
                                WorkspaceSheet.RENAME_DOC -> "编辑笔记本信息"
                                WorkspaceSheet.LAN_SYNC -> "局域网协作与同步"
                                WorkspaceSheet.SETTINGS -> "设置"
                                WorkspaceSheet.TEXT_INSERT -> if (state.editingTextId != null) "编辑文本注释" else "插入文本注释"
                                WorkspaceSheet.OCR_RESULT -> if (state.ocrResultIsText) "手写转文字" else "识别结果"
                                else -> ""
                            }
                            GeminiSectionTitle(title, Modifier.weight(1f))
                            GeminiPinButton(state.insertPinned, { state.insertPinned = it })
                            IconButton(onClick = { state.activeSheet = null }) { Icon(Icons.Rounded.Close, "关闭") }
                        }
                        WorkspaceSheetContainer(currentSheet, currentSheet.scrollOwner, Modifier.weight(1f)) {
                            sheetContent(currentSheet)
                        }
                    }
                }
            } else if (currentSheet == WorkspaceSheet.RUST_CALC && !isAiFullscreen) {
                androidx.compose.ui.window.Dialog(onDismissRequest = { state.activeSheet = null },
                    properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
                    Box(Modifier.fillMaxSize().systemBarsPadding().imePadding(), contentAlignment = Alignment.Center) { sheetContent(currentSheet) }
                }
            } else if (currentSheet != null && !isAiFullscreen) {
                ModalBottomSheet(onDismissRequest = { state.activeSheet = null },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
                    WorkspaceSheetContainer(currentSheet, currentSheet.scrollOwner, Modifier.imePadding()) {
                        sheetContent(currentSheet)
                    }
                }
            }
            androidx.compose.runtime.DisposableEffect(sideSheet) { onDispose { state.sideSheetBounds = null } }
            // 6. Android Gemini Orca AI Window Host (Default Right-Docked + Samsung Pop-up Floating / Resizable / Minimizable / Fullscreen)
            if (state.showGeminiAi) {
                GeminiWindowHost(
                    ocr = localOcrEngine,
                    state = state,
                    orcaClient = orcaClient,
                    actions = actions
                )
            }

            // 7. Offline GeoGebra 5.4 Gemini-Style Multi-Mode Popup Window Host
            if (state.geoGebraOpen) {
                GeoGebraWindowHost(
                    state = state,
                    controller = geoGebraController
                )
            }

            // 8. In-App Floating Video Player Window Host (Bilibili / YouTube / Direct MP4)
            if (state.courseOpen) {
                WebBrowserWindowHost(
                    onFullscreen = { state.courseFullscreen = it },
                    onInsert = { bitmap ->
                        if (locked) {
                            bitmap.recycle()
                            android.widget.Toast.makeText(updateContext, "请先解锁当前参考栏", android.widget.Toast.LENGTH_SHORT).show()
                        } else actions.onInsertVideoSnapshot(bitmap)
                    },
                    onClose = { state.courseOpen = false }
                )
            }
            val playingVideo = state.activeVideoCard
            if (playingVideo != null) {
                VideoPlayerWindowHost(
                    state = state,
                    video = playingVideo,
                    onInsertNoteCard = { note -> actions.onInsertTextCenter(note) },
                    onCaptureSnapshotToCanvas = { bmp -> actions.onInsertVideoSnapshot(bmp) },
                    onOpenExternal = { url -> actions.onOpenExternalUrl(url) },
                    onClose = { state.activeVideoCard = null }
                )
            }

            val room = state.room
            if (room != null && room.guest && room.followViewport && !room.localViewportFollowing) {
                Button(
                    onClick = room::resumeViewportFollow,
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 80.dp),
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                ) { Text("回到讲师视角") }
            }
            if (state.calculatorVisible && !isAiFullscreen) {
                val calculatorContext = androidx.compose.ui.platform.LocalContext.current
                CalculatorWindowHost(state) { latex ->
                    if (!locked) actions.onTeachingFormula(latex)
                    android.widget.Toast.makeText(calculatorContext,
                        if (locked) "请先解锁当前参考栏" else "已插入画布",
                        android.widget.Toast.LENGTH_SHORT).show()
                }
            }

            // 9. Left-Sliding Bookshelf Drawer (opens from left edge)
            if (state.showBookshelfDrawer && !isAiFullscreen) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.28f))
                        .clickable { state.showBookshelfDrawer = false }
                )
            }
            AnimatedVisibility(
                visible = state.showBookshelfDrawer && !isAiFullscreen,
                enter = slideInHorizontally { -it } + fadeIn(),
                exit = slideOutHorizontally { -it } + fadeOut(),
                modifier = Modifier.align(Alignment.CenterStart)
            ) {
                Surface(
                    shape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                    border = GeminiTokens.FrameBorder,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 8.dp,
                    shadowElevation = GeminiTokens.WindowElevation,
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(360.dp)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                ) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = GeminiTokens.SheetHorizontalPadding, end = 12.dp, top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            GeminiSectionTitle("我的书架")
                            IconButton(onClick = { state.showBookshelfDrawer = false }) {
                                Icon(Icons.Rounded.Close, contentDescription = "关闭书架")
                            }
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            BookshelfSheet(
                                state = state,
                                actions = actions,
                                onDismissDrawer = { state.showBookshelfDrawer = false }
                            )
                        }
                    }
                }
            }
        }
    }
}


/**
 * Samsung One UI Pop-up Window + Right-Docked Split Panel host for Android Gemini Orca AI.
 * Touches outside the window pass directly through to the 90Hz MathBoardCanvasView underneath.
 */
@Composable
private fun GeminiWindowHost(
    ocr: OfflineOcrRouter,
    state: GeminiWorkspaceState,
    orcaClient: OrcaAiClient,
    actions: GeminiWorkspaceActions
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val chatScope = rememberCoroutineScope()
    var editingPrompts by remember { mutableStateOf(false) }
    val chat = remember { AssistantConversation(chatScope) { editingPrompts = true } }
    if (editingPrompts) PromptSettingsDialog { editingPrompts = false }
    LaunchedEffect(ocr.assistantDraft) {
        ocr.assistantDraft?.let { draft ->
            chat.input.value = listOf(chat.input.value, draft).filter { it.isNotBlank() }.joinToString("\n")
            ocr.assistantDraft = null
            state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
        }
    }
    val saved = remember {
        WindowLayoutStore.load(
            context = context,
            key = "ai",
            defaultMode = AiWindowMode.DOCKED_RIGHT,
            defaultDockedW = 430f,
            defaultFloatW = 430f,
            defaultFloatH = 600f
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
        mutableStateOf(if (saved.mode == AiWindowMode.MINIMIZED) AiWindowMode.DOCKED_RIGHT else saved.mode)
    }

    LaunchedEffect(Unit) {
        if (saved.mode != AiWindowMode.MINIMIZED) {
            state.aiWindowMode = saved.mode
        }
    }

    fun persistBounds() {
        WindowLayoutStore.save(
            context = context,
            key = "ai",
            mode = state.aiWindowMode,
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
        onDispose { state.aiBounds = null; persistBounds() }
    }

    val handleModeChange: (AiWindowMode) -> Unit = { newMode ->
        if (state.aiWindowMode != AiWindowMode.MINIMIZED) {
            lastExpandedMode = state.aiWindowMode
        }
        state.aiWindowMode = newMode
        persistBounds()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val maxWpx = with(density) { maxWidth.toPx() }
        val maxHpx = with(density) { maxHeight.toPx() }

        when (state.aiWindowMode) {
            AiWindowMode.DOCKED_RIGHT -> {
                val maxAllowedDockDp = (maxWidth.value * 0.62f).coerceAtLeast(340f)
                val panelWidth = dockedWidthDp.coerceIn(330f, maxAllowedDockDp).dp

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
                        shape = GeminiTokens.SheetShape, border = GeminiTokens.FrameBorder,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shadowElevation = GeminiTokens.WindowElevation,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { state.aiBounds = it.boundsInRoot() }
                            .clip(GeminiTokens.SheetShape)
                    ) {
                        AssistantPanel(
                            chat = chat,
                            darkTheme = state.isDarkUi,
                            orcaClient = orcaClient,
                            initialIncludeCanvas = state.aiInitialIncludeCanvas,
                            windowMode = AiWindowMode.DOCKED_RIGHT,
                            onChangeWindowMode = handleModeChange,
                            onCaptureCanvasSnapshot = { actions.onCaptureCanvasSnapshot() },
                            onCaptureSelectionSnapshot = { actions.onCaptureSelectionSnapshot() },
                            onInsertFormulaToCanvas = { latex -> actions.onInsertFormulaBlocks(latex) },
                            onInsertTextToCanvas = actions::onInsertRichNote,
                            onSendFormulaToGeoGebra = { latex -> actions.onSendLatexToGeoGebra(latex) },
                            onOpenSettings = { state.activeSheet = WorkspaceSheet.SETTINGS },
                            onRequestMicPermission = { actions.onRequestMicPermission() },
                            onClose = { state.showGeminiAi = false }
                        )
                    }

                    // Left-edge drag divider to resize the Right-Docked panel smoothly
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(16.dp)
                            .height(72.dp)
                            .pointerInput(maxAllowedDockDp) {
                                detectDragGestures(onDragEnd = { persistBounds() }) { change, dragAmount ->
                                    change.consume()
                                    val deltaDp = dragAmount.x / density.density
                                    dockedWidthDp = (dockedWidthDp - deltaDp).coerceIn(330f, maxAllowedDockDp)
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
                val maxWinW = (maxWidth.value - 24f).coerceAtLeast(340f)
                val maxWinH = (maxHeight.value - 64f).coerceAtLeast(380f)
                val curW = floatingWidthDp.coerceIn(330f, maxWinW)
                val curH = floatingHeightDp.coerceIn(380f, maxWinH)
                val curWpx = with(density) { curW.dp.toPx() }
                val curHpx = with(density) { curH.dp.toPx() }

                val initX = (maxWpx - curWpx - with(density) { 24.dp.toPx() }).coerceAtLeast(12f)
                val initY = with(density) { 78.dp.toPx() }.coerceAtMost((maxHpx - curHpx - 16f).coerceAtLeast(16f))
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
                        shape = GeminiTokens.SheetShape, border = GeminiTokens.FrameBorder,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shadowElevation = GeminiTokens.WindowElevation,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { state.aiBounds = it.boundsInRoot() }
                            .clip(GeminiTokens.SheetShape)
                    ) {
                        AssistantPanel(
                            chat = chat,
                            darkTheme = state.isDarkUi,
                            orcaClient = orcaClient,
                            initialIncludeCanvas = state.aiInitialIncludeCanvas,
                            windowMode = AiWindowMode.FLOATING,
                            onChangeWindowMode = handleModeChange,
                            dragHandleModifier = dragModifier,
                            onCaptureCanvasSnapshot = { actions.onCaptureCanvasSnapshot() },
                            onCaptureSelectionSnapshot = { actions.onCaptureSelectionSnapshot() },
                            onInsertFormulaToCanvas = { latex -> actions.onInsertFormulaBlocks(latex) },
                            onInsertTextToCanvas = actions::onInsertRichNote,
                            onSendFormulaToGeoGebra = { latex -> actions.onSendLatexToGeoGebra(latex) },
                            onOpenSettings = { state.activeSheet = WorkspaceSheet.SETTINGS },
                            onRequestMicPermission = { actions.onRequestMicPermission() },
                            onClose = { state.showGeminiAi = false }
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
                                        .coerceIn(330f, maxWinW)
                                    floatingHeightDp = (floatingHeightDp + dragAmount.y / density.density)
                                        .coerceIn(380f, maxWinH)
                                }
                            }
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize().padding(6.dp)) {
                            val w = size.width
                            val h = size.height
                            drawLine(
                                color = gripColor,
                                start = Offset(w * 0.25f, h),
                                end = Offset(w, h * 0.25f),
                                strokeWidth = 3.2f,
                                cap = StrokeCap.Round
                            )
                            drawLine(
                                color = gripColor,
                                start = Offset(w * 0.62f, h),
                                end = Offset(w, h * 0.62f),
                                strokeWidth = 3.2f,
                                cap = StrokeCap.Round
                            )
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
                    bubbleOffsetY = (maxHpx * 0.36f).coerceIn(80f, (maxHpx - bubblePx - 100f).coerceAtLeast(80f))
                }
                val bx = bubbleOffsetX.coerceIn(10f, (maxWpx - bubblePx - 10f).coerceAtLeast(10f))
                val by = bubbleOffsetY.coerceIn(48f, (maxHpx - bubblePx - 48f).coerceAtLeast(48f))

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = GeminiTokens.FrameBorder,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .offset { IntOffset(bx.roundToInt(), by.roundToInt()) }
                        .size(bubbleSizeDp)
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
                            state.aiWindowMode = if (lastExpandedMode == AiWindowMode.MINIMIZED) {
                                AiWindowMode.FLOATING
                            } else {
                                lastExpandedMode
                            }
                            persistBounds()
                        }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        GeminiSparkleIcon(size = 28.dp)
                    }
                }
            }

            AiWindowMode.FULLSCREEN -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    AssistantPanel(
                        chat = chat,
                        darkTheme = state.isDarkUi,
                        orcaClient = orcaClient,
                        initialIncludeCanvas = state.aiInitialIncludeCanvas,
                        windowMode = AiWindowMode.FULLSCREEN,
                        onChangeWindowMode = handleModeChange,
                        onCaptureCanvasSnapshot = { actions.onCaptureCanvasSnapshot() },
                        onCaptureSelectionSnapshot = { actions.onCaptureSelectionSnapshot() },
                        onInsertFormulaToCanvas = { latex -> actions.onInsertFormulaBlocks(latex) },
                        onInsertTextToCanvas = actions::onInsertRichNote,
                        onSendFormulaToGeoGebra = { latex -> actions.onSendLatexToGeoGebra(latex) },
                        onOpenSettings = {
                            state.activeSheet = WorkspaceSheet.SETTINGS
                        },
                        onRequestMicPermission = { actions.onRequestMicPermission() },
                        onClose = { state.showGeminiAi = false }
                    )
                }
            }
        }
    }
}

private fun routeOcr(
    state: GeminiWorkspaceState, actions: GeminiWorkspaceActions, router: OfflineOcrRouter,
    target: OcrDestination, text: String, formula: Boolean
) {
    if (target != OcrDestination.EDIT) state.activeSheet = null
    when (target) {
        OcrDestination.REPLACE -> if (formula) actions.onReplaceStrokesWithFormula(text.trim(), state.formulaBgColor)
            else actions.onReplaceStrokesWithText(text.trim())
        OcrDestination.INSERT -> if (formula) actions.onInsertFormulaBlocks(text.trim(), state.formulaBgColor)
            else actions.onInsertTextNearStrokes(text.trim())
        OcrDestination.EDIT -> {
            state.formulaInitialLatex = text
            state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
        }
        OcrDestination.GEOMETRY -> actions.onSendLatexToGeoGebra(text)
        OcrDestination.ASSISTANT -> {
            router.assistantDraft = text
            state.aiInitialIncludeCanvas = false
            state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
            state.showGeminiAi = true
        }
    }
}

/** Share the exact same graph callbacks with the instrumentation render host. */
@Composable
internal fun RustCalcSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions, embedded: Boolean = false) {
    val seed = androidx.compose.runtime.remember { state.calculatorGraph }
    androidx.compose.runtime.LaunchedEffect(Unit) { state.calculatorGraph = null }
    RustCalcSheet(
        state.graphToEdit, state.isDarkUi, actions::onSendLatexToGeoGebra,
        actions::onSaveGraph, { actions.onInsertFormulaBlocks(it) },
        { state.activeSheet = null }, embedded = embedded, seed = seed
    )
}
