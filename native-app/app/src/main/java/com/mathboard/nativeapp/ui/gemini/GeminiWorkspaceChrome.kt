package com.mathboard.nativeapp.ui.gemini

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Create
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Functions
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.GridOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShowChart
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import com.mathboard.nativeapp.model.isHandwriting
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.viewinterop.AndroidView
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.math.LiveLatexPreviewView
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.OfflineOcrRouter
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import com.mathboard.nativeapp.ui.TeachingPalette
import kotlinx.coroutines.launch

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
interface GeminiWorkspaceActions {
    suspend fun bookSummaries():List<com.mathboard.nativeapp.storage.BookSummary>
    fun selectBook(id:String,paneIndex:Int?=null)
    fun toggleCompare()
    fun swapPanes()
    fun copyAcross(whole: Boolean)
    fun changePane(i:Int, delta:Int, book:NotebookDoc?, lock:Boolean)
    fun onSelectTool(tool: ToolType)
    fun onSelectColor(color: Int)
    fun onLassoMode(mode: LassoMode)
    fun onChangeWidth(width: Float)
    fun onChangePenNibStyle(style: PenNibStyle)
    fun onChangePenPressure(sensitivity: Float)
    fun onChangePencilGrade(grade: PencilGrade)
    fun onTogglePencilTilt(enabled: Boolean)
    fun onChangeHighlighterWidth(width: Float)
    fun onChangeHighlighterAlpha(alpha: Int)
    fun onChangeEraserMode(mode: EraserMode)
    fun onChangeEraserRadius(radius: Float)
    fun onToggleEraserHighlighterOnly(enabled: Boolean)
    fun onClearPageHandwriting()
    fun onChangeLaserRadius(radius: Float)
    fun onStraightHighlighter(enabled: Boolean)
    fun onShapeStyle(dashed: Boolean, filled: Boolean, doubleArrow: Boolean)
    fun onChangeLaserMode(mode: LaserMode)
    fun onChangeLaserColor(color: Int)
    fun onChangeLaserDuration(durationMs: Int)
    fun onToggleAutoStraighten(enabled: Boolean)
    fun onToggleStylusOnly(enabled: Boolean)
    fun onSelectCanvasMode(mode: CanvasMode)
    fun onSelectPaperStyle(style: PaperStyle)
    fun onSelectPaperTheme(theme: PaperTheme)
    fun onUndo()
    fun onRedo()
    fun onResetZoom()
    fun onToggleBookmark()
    fun onNavigatePage(delta: Int)
    fun onJumpToPage(idx: Int)
    fun onAddPage()
    fun onApplyTemplate()
    fun onDesignChange(design: com.mathboard.nativeapp.model.NotebookDesign)
    fun onImportArtwork(cover: Boolean)
    fun onDeletePage(idx: Int)
    fun onToggleGeoGebra()
    fun onOpenDynamicGeo()
    fun onToggleFocusMode()
    fun onToggleHideStatusBar(hide: Boolean)
    fun onRunOcr()
    fun onToggleUseLocalFormulaOcr(useLocal: Boolean)
    fun onDownloadLocalFormulaModel()
    fun onCancelLocalFormulaModel()
    fun onDeleteLocalFormulaModel()
    fun onDownloadHandwritingModel()
    fun onDeleteHandwritingModel()
    fun onConvertHandwritingToText()
    fun onReplaceStrokesWithFormula(latex: String, bgColor: Int = android.graphics.Color.TRANSPARENT)
    fun onReplaceStrokesWithText(text: String)
    fun onInsertTextNearStrokes(text: String)
    fun onScaleSelection(factor: Float)
    fun onDuplicateSelection()
    fun onDeleteSelection()
    fun onEditSelectedCard()
    fun onPlaySelectedVideo()
    fun onReplaceSelectedVideoCover()
    fun onSendSelectionToGeoGebra()
    fun onInsertFormulaBlocks(rawLatex: String, bgColor: Int = android.graphics.Color.TRANSPARENT)
    fun onUpdateFormulaCard(id: String, newLatex: String, bgColor: Int = android.graphics.Color.TRANSPARENT)
    fun onSendLatexToGeoGebra(latex: String)
    fun onSaveGraph(card: GraphCard)
    fun onEditGraph()
    fun onInsertTextAt(worldX: Float, worldY: Float, text: String)
    fun onInsertTextCenter(text: String)
    fun onUpdateTextCard(id: String, newText: String)
    fun onImportGgbCard()
    fun onPickGalleryImage()
    fun onPickLocalVideo()
    fun onSmartClipboardPaste()
    fun onInsertVideoUrl(url: String, timestamp: String)
    fun onInsertVideoSnapshot(bmp: Bitmap)
    fun onOpenExternalUrl(url: String)
    fun onImportPdf()
    fun onExportPdf()
    fun onExportPng()
    fun onExportMathNote()
    fun onImportMathNote()
    fun onCurrentNotebook(): NotebookDoc
    fun onSelectNotebook(doc: NotebookDoc)
    fun onCreateNotebook(count: Int)
    suspend fun onDuplicateNotebook(docId: String)
    fun onDeleteNotebook(docId: String)
    fun onRenameNotebook(title: String, subject: String)
    fun onAddQuickColor(color: Int)
    fun onRemoveQuickColor(color: Int)
    fun onCaptureCanvasSnapshot(): Bitmap?
    fun onCaptureSelectionSnapshot(): Bitmap?
    fun onRequestMicPermission()
    suspend fun onSyncPush(url: String): String
    suspend fun onSyncPull(url: String): String
}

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
        val isAiFullscreen = (state.showGeminiAi && state.aiWindowMode == AiWindowMode.FULLSCREEN) ||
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
                        Box(Modifier.weight(if(i==0)state.desk.fraction else 1f-state.desk.fraction).fillMaxHeight().border(if (i == comparison.active.ordinal) 2.dp else 0.5.dp,
                            if (i == comparison.active.ordinal) Color(0xff1a73e8) else Color.LightGray))
                    }
                }
            }
            (actions as? com.mathboard.nativeapp.MainActivity)?.let { TapeControls(it) }
            if (comparison != null) CompareDivider(state.desk)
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
                else CompareHeader(comparison, actions, state.compareTick,state.desk)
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
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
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
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    modifier = Modifier
                        .geminiAuroraBorder(active = true, cornerRadius = 28.dp, strokeWidth = 1.6.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 10.dp, vertical = 4.dp),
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
                    WorkspaceSheet.LAN_SYNC -> LanSyncSheet(state, lanSyncClient, actions)
                    WorkspaceSheet.SETTINGS -> SettingsSheet(state, ocrClient, localOcrEngine, orcaLanClient, actions)
                    WorkspaceSheet.TEXT_INSERT -> TextInsertSheet(state, actions)
                    WorkspaceSheet.OCR_RESULT -> OcrResultSheet(state, actions, localOcrEngine)
                }
            }
            if (sideSheet && !isAiFullscreen && !state.focusMode && currentSheet != null) {
                Surface(
                    modifier = Modifier.align(if (currentSheet == WorkspaceSheet.RENAME_DOC) Alignment.CenterStart else Alignment.CenterEnd)
                        .statusBarsPadding().navigationBarsPadding()
                        .imePadding().padding(top = 64.dp, bottom = 10.dp,
                            start = if (currentSheet == WorkspaceSheet.RENAME_DOC) 10.dp else 0.dp,
                            end = if (currentSheet == WorkspaceSheet.RENAME_DOC) 0.dp else 10.dp)
                        .fillMaxHeight().width(if (currentSheet == WorkspaceSheet.RUST_CALC) 520.dp else 420.dp)
                        .onGloballyPositioned { state.sideSheetBounds = it.boundsInRoot() },
                    shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, shadowElevation = 8.dp
                ) {
                    Column {
                        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 12.dp, top = 6.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (state.insertOpen) TextButton(onClick = { state.activeSheet = null }) { Text("‹  返回插入") }
                            if (currentSheet == WorkspaceSheet.RUST_CALC) Text("函数图像", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.weight(1f))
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

            if (state.calculatorVisible && !isAiFullscreen) {
                val calculatorContext = androidx.compose.ui.platform.LocalContext.current
                CalculatorWindowHost(state) { latex ->
                    if (!locked) actions.onInsertFormulaBlocks(latex)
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
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 8.dp,
                    shadowElevation = 20.dp,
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
                                .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("我的书架", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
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
    val chat = remember { AssistantConversation(chatScope) }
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
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 6.dp,
                        shadowElevation = 16.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { state.aiBounds = it.boundsInRoot() }
                            .geminiAuroraBorder(active = true, cornerRadius = 24.dp, strokeWidth = 1.4.dp)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        GeminiAssistantScreen(
                            chat = chat,
                            darkTheme = state.isDarkUi,
                            orcaClient = orcaClient,
                            initialIncludeCanvas = state.aiInitialIncludeCanvas,
                            windowMode = AiWindowMode.DOCKED_RIGHT,
                            onChangeWindowMode = handleModeChange,
                            onCaptureCanvasSnapshot = { actions.onCaptureCanvasSnapshot() },
                            onCaptureSelectionSnapshot = { actions.onCaptureSelectionSnapshot() },
                            onInsertFormulaToCanvas = { latex -> actions.onInsertFormulaBlocks(latex) },
                            onInsertTextToCanvas = { text -> actions.onInsertTextCenter(text) },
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
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        tonalElevation = 8.dp,
                        shadowElevation = 22.dp,
                        modifier = Modifier
                            .fillMaxSize()
                            .onGloballyPositioned { state.aiBounds = it.boundsInRoot() }
                            .geminiAuroraBorder(active = true, cornerRadius = 24.dp, strokeWidth = 1.6.dp)
                            .clip(RoundedCornerShape(24.dp))
                    ) {
                        GeminiAssistantScreen(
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
                            onInsertTextToCanvas = { text -> actions.onInsertTextCenter(text) },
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
                    GeminiAssistantScreen(
                        chat = chat,
                        darkTheme = state.isDarkUi,
                        orcaClient = orcaClient,
                        initialIncludeCanvas = state.aiInitialIncludeCanvas,
                        windowMode = AiWindowMode.FULLSCREEN,
                        onChangeWindowMode = handleModeChange,
                        onCaptureCanvasSnapshot = { actions.onCaptureCanvasSnapshot() },
                        onCaptureSelectionSnapshot = { actions.onCaptureSelectionSnapshot() },
                        onInsertFormulaToCanvas = { latex -> actions.onInsertFormulaBlocks(latex) },
                        onInsertTextToCanvas = { text -> actions.onInsertTextCenter(text) },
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

@Composable
internal fun GeminiActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.clip(RoundedCornerShape(18.dp)).clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
            Spacer(Modifier.height(8.dp))
            Text(title, fontSize = 13.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}

internal val WorkspaceSheet.scrollOwner: ScrollOwner
    get() = when (this) {
        WorkspaceSheet.VIDEO_INSERT, WorkspaceSheet.RENAME_DOC,
        WorkspaceSheet.LAN_SYNC, WorkspaceSheet.TEXT_INSERT -> ScrollOwner.SHELL
        WorkspaceSheet.INSERT_HUB, WorkspaceSheet.BRUSH_PAPER, WorkspaceSheet.NOTEBOOK,
        WorkspaceSheet.FORMULA_EDITOR, WorkspaceSheet.RUST_CALC, WorkspaceSheet.CALCULATOR,
        WorkspaceSheet.BOOKSHELF, WorkspaceSheet.PAGE_NAV, WorkspaceSheet.MORE_HUB,
        WorkspaceSheet.SETTINGS, WorkspaceSheet.OCR_RESULT -> ScrollOwner.CONTENT
    }
