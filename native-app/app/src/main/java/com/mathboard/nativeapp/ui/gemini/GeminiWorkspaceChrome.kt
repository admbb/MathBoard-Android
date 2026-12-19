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
import androidx.compose.foundation.verticalScroll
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
import com.mathboard.nativeapp.network.LocalFormulaOcrEngine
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
    localOcrEngine: LocalFormulaOcrEngine,
    lanSyncClient: LanSyncClient,
    geoGebraController: GeoGebraSidebarController,
    actions: GeminiWorkspaceActions
) {
    val updateContext = LocalContext.current
    LaunchedEffect(Unit) {
        val update = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching { AppUpdates.check() }.getOrNull()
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
                    WorkspaceSheet.CALCULATOR -> CalculatorSheet()
                    WorkspaceSheet.VIDEO_INSERT -> VideoInsertSheet(state, actions)
                    WorkspaceSheet.BOOKSHELF -> BookshelfSheet(state, actions)
                    WorkspaceSheet.PAGE_NAV -> PageNavSheet(state, actions)
                    WorkspaceSheet.MORE_HUB -> MoreHubSheet(state, actions)
                    WorkspaceSheet.RENAME_DOC -> RenameDocSheet(state, actions)
                    WorkspaceSheet.LAN_SYNC -> LanSyncSheet(state, lanSyncClient, actions)
                    WorkspaceSheet.SETTINGS -> SettingsSheet(state, ocrClient, localOcrEngine, orcaLanClient, actions)
                    WorkspaceSheet.TEXT_INSERT -> TextInsertSheet(state, actions)
                    WorkspaceSheet.OCR_RESULT -> OcrResultSheet(state, actions)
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
                        val simple = currentSheet in listOf(WorkspaceSheet.VIDEO_INSERT, WorkspaceSheet.RENAME_DOC, WorkspaceSheet.LAN_SYNC, WorkspaceSheet.TEXT_INSERT, WorkspaceSheet.OCR_RESULT)
                        Box(Modifier.weight(1f).then(if (simple) Modifier.verticalScroll(rememberScrollState()) else Modifier)) {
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
                    Box(Modifier.imePadding()) { sheetContent(currentSheet) }
                }
            }
            androidx.compose.runtime.DisposableEffect(sideSheet) { onDispose { state.sideSheetBounds = null } }
            // 6. Android Gemini Orca AI Window Host (Default Right-Docked + Samsung Pop-up Floating / Resizable / Minimizable / Fullscreen)
            if (state.showGeminiAi) {
                GeminiWindowHost(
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
    state: GeminiWorkspaceState,
    orcaClient: OrcaAiClient,
    actions: GeminiWorkspaceActions
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val chatScope = rememberCoroutineScope()
    val chat = remember { AssistantConversation(chatScope) }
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
private fun BrushPaperSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.canvasMode == CanvasMode.A4_PAGED) {
            TextButton(onClick = { state.activeSheet = WorkspaceSheet.NOTEBOOK }) { Text("A4 笔记本设置") }
        }
        Text("纸张与常用色", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

        // Curated swatches with Notability-style white checkmark + quick-slot management
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(TeachingPalette.curatedSwatches) { _, c ->
                val sel = c == state.activeColor
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .border(if (sel) 2.5.dp else 1.dp, if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .padding(3.dp)
                        .clickable { actions.onSelectColor(c) }
                ) {
                    Box(Modifier.fillMaxSize().clip(CircleShape).background(Color(c)))
                    if (sel) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "已选中",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val inQuick = state.quickColors.contains(state.activeColor)
            FilledTonalButton(
                enabled = !inQuick && state.quickColors.size < 10,
                onClick = { actions.onAddQuickColor(state.activeColor) },
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
            ) {
                Text(if (inQuick) "已在快捷笔色" else "+ 加入快捷笔色 (${state.quickColors.size}/10)", fontSize = 12.sp)
            }
            if (inQuick && state.quickColors.size > 1) {
                TextButton(
                    onClick = { actions.onRemoveQuickColor(state.activeColor) },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text("移出快捷栏", color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                }
            }
        }

        // Material 3 Switches
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("钢笔与铅笔停笔自动规整", fontSize = 14.5.sp)
            Switch(checked = state.autoStraighten, onCheckedChange = { actions.onToggleAutoStraighten(it) })
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("S Pen 专用防误触（手指仅拖动画布）", fontSize = 14.5.sp)
            Switch(checked = state.stylusOnly, onCheckedChange = { actions.onToggleStylusOnly(it) })
        }

        HorizontalDivider()

        Text("纸张模板", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperStyle.values().forEach { ps ->
                FilterChip(
                    selected = !state.pageHasArt && !state.pageIsPdf && state.paperStyle == ps,
                    enabled = !state.pageIsPdf && !(state.design.coverPage && state.pageIndex == 0),
                    onClick = { actions.onSelectPaperStyle(ps) },
                    label = { Text(ps.label, fontSize = 12.sp) }
                )
            }
        }

        Text("IPS 护眼主题（自动同步明暗界面）", fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PaperTheme.values().forEach { pt ->
                val active = state.paperTheme == pt
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(pt.pageColor),
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .border(if (active) 2.dp else 1.dp, if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
                        .clickable { actions.onSelectPaperTheme(pt) }
                ) {
                    Text(
                        text = pt.label.substringBefore("（"),
                        fontSize = 11.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                        color = if (pt.isDark) Color.White else Color(0xFF1C1C1E),
                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                        maxLines = 1
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun FormulaEditorSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var latex by remember(state.formulaInitialLatex) {
        mutableStateOf(state.formulaInitialLatex.ifBlank { "f(x) = \\frac{1}{2}x^2 - 2x + 1" })
    }
    var selectedBg by remember(state.editingFormulaId, state.formulaBgColor) {
        mutableStateOf(state.formulaBgColor)
    }
    val bgChoices = remember {
        listOf(
            android.graphics.Color.TRANSPARENT to "透明",
            android.graphics.Color.parseColor("#FFFFFF") to "纯白",
            android.graphics.Color.parseColor("#FFFBEB") to "米黄",
            android.graphics.Color.parseColor("#EFF6FF") to "淡蓝",
            android.graphics.Color.parseColor("#ECFDF5") to "浅绿",
            android.graphics.Color.parseColor("#1E293B") to "深灰"
        )
    }
    val isDarkBg = selectedBg == android.graphics.Color.parseColor("#1E293B")
    val inkColor = when {
        selectedBg == android.graphics.Color.TRANSPARENT -> MaterialTheme.colorScheme.onSurface.toArgb()
        isDarkBg -> android.graphics.Color.parseColor("#F8FAFC")
        else -> android.graphics.Color.parseColor("#0F172A")
    }
    val previewSurfaceColor = if (selectedBg == android.graphics.Color.TRANSPARENT) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        Color(selectedBg)
    }
    val symbols = listOf("\\frac{}{}", "\\sqrt{}", "^{}", "_{}", "\\int", "\\sum", "\\pi", "\\theta", "\\Delta", "\\mathbb{R}", "\\le", "\\ge", "\\neq", "\\pm", "\\infty", "\\\\")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("LaTeX 公式编辑器", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            if (NativeMathRenderer.isPublicationFontReady) "KaTeX 专业数学印刷字体实时排版" else "实时原生公式排版",
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = previewSurfaceColor,
            modifier = Modifier
                .fillMaxWidth()
                .height(92.dp)
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(18.dp))
        ) {
            AndroidView(
                factory = { ctx -> LiveLatexPreviewView(ctx).apply { textColor = inkColor; this.latex = latex } },
                update = { v -> v.textColor = inkColor; v.latex = latex },
                modifier = Modifier.fillMaxSize()
            )
        }
        // Formula Card Background Picker (Transparent default + curated tints)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("卡片背景", fontSize = 12.5.sp, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            bgChoices.forEach { (bgInt, label) ->
                val sel = selectedBg == bgInt
                FilterChip(
                    selected = sel,
                    onClick = {
                        selectedBg = bgInt
                        state.formulaBgColor = bgInt
                    },
                    label = { Text(label, fontSize = 12.sp) }
                )
            }
        }
        OutlinedTextField(
            value = latex,
            onValueChange = { latex = it },
            label = { Text("输入 LaTeX（支持 $...$ / $$...$$ 多块拆分）") },
            minLines = 2,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            symbols.forEach { sym ->
                FilledTonalButton(
                    onClick = { latex += sym },
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(sym, fontSize = 12.5.sp)
                }
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = {
                if (latex.isNotBlank()) { state.activeSheet = null; state.editingFormulaId = null; actions.onSendLatexToGeoGebra(latex) }
            }) { Text("发到 GeoGebra") }
            Spacer(Modifier.width(10.dp))
            Button(onClick = {
                if (latex.isNotBlank()) {
                    val editId = state.editingFormulaId
                    state.activeSheet = null
                    state.editingFormulaId = null
                    if (editId != null) actions.onUpdateFormulaCard(editId, latex.trim(), selectedBg)
                    else actions.onInsertFormulaBlocks(latex, selectedBg)
                }
            }) { Text(if (state.editingFormulaId != null) "保存修改" else "插入公式卡片") }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun VideoInsertSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var url by remember { mutableStateOf("") }
    var ts by remember { mutableStateOf("00:00") }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("插入视频笔记卡片", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text("可直接粘贴抖音分享文案、B 站或 YouTube 链接。视频受限时可从卡片外部打开。", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(
            onClick = {
                state.activeSheet = null
                actions.onPickLocalVideo()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("选择本地视频", fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider()
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("视频链接、抖音分享文案或 BV 号") },
            maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = ts,
            onValueChange = { ts = it },
            label = { Text("时间戳备注（例如 05:20）") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { state.activeSheet = null }) { Text("取消") }
            Spacer(Modifier.width(8.dp))
            Button(enabled = url.isNotBlank(), onClick = {
                val u = url.trim(); val t = ts.trim()
                state.activeSheet = null
                actions.onInsertVideoUrl(u, t)
            }) { Text("解析并插入") }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun MoreHubSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (state.canvasMode == CanvasMode.A4_PAGED && !state.insertWide) {
            GeminiActionCard(Icons.Rounded.AutoStories, "A4 笔记本设置", "翻页手势、默认模板和封面", Modifier.fillMaxWidth()) {
                state.activeSheet = WorkspaceSheet.NOTEBOOK
            }
        }
        Text("导出、同步与偏好", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        if (state.insertWide) {
            @Composable fun action(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, click: () -> Unit) {
                Surface(onClick = click, modifier = Modifier.fillMaxWidth(), shape = GeminiTokens.CardShape,
                    color = MaterialTheme.colorScheme.surfaceContainer) {
                    Row(Modifier.padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icon, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(12.dp))
                        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (state.canvasMode == CanvasMode.A4_PAGED) action("A4 笔记本设置", Icons.Rounded.AutoStories) { state.activeSheet = WorkspaceSheet.NOTEBOOK }
            action("导出批注 PDF", Icons.Rounded.PictureAsPdf) { state.activeSheet = null; actions.onExportPdf() }
            action("导出当前页 PNG", Icons.Rounded.Image) { state.activeSheet = null; actions.onExportPng() }
            action("专注全屏书写", Icons.Rounded.Fullscreen) { state.activeSheet = null; actions.onToggleFocusMode() }
            action("备份 .mathnote", Icons.Rounded.Save) { state.activeSheet = null; actions.onExportMathNote() }
            action("恢复 .mathnote", Icons.Rounded.UploadFile) { state.activeSheet = null; actions.onImportMathNote() }
            action("局域网协作与同步", Icons.Rounded.CloudSync) { state.activeSheet = WorkspaceSheet.LAN_SYNC }
            action("编辑笔记本信息", Icons.Rounded.Description) { state.activeSheet = WorkspaceSheet.RENAME_DOC }
            action("在线 AI 与 Orca", Icons.Rounded.Settings) { state.activeSheet = WorkspaceSheet.SETTINGS }
        } else {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.PictureAsPdf, "导出批注 PDF", "矢量高清讲义", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onExportPdf()
            }
            GeminiActionCard(Icons.Rounded.Image, "导出当前页 PNG", "高分图片保存", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onExportPng()
            }
            GeminiActionCard(Icons.Rounded.Fullscreen, "专注全屏书写", "隐藏全部工具栏", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onToggleFocusMode()
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.Save, "备份 .mathnote", "完整矢量存档", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onExportMathNote()
            }
            GeminiActionCard(Icons.Rounded.UploadFile, "恢复 .mathnote", "导入已有备份", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onImportMathNote()
            }
            GeminiActionCard(Icons.Rounded.CloudSync, "局域网协作与同步", "房间与笔记同步", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.LAN_SYNC
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.Description, "编辑笔记本信息", "修改标题与学科", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.RENAME_DOC
            }
            GeminiActionCard(Icons.Rounded.Settings, "在线 AI 与 Orca", "模型、密钥、工作区", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.SETTINGS
            }
        }

        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Pencil 模式（S Pen 专用书写）", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("开启后 S Pen 书写，手指滑动平移画布不误画", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.stylusOnly,
                onCheckedChange = { actions.onToggleStylusOnly(it) }
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("隐藏顶部系统状态栏", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("隐藏时间、电量与通知图标（下滑顶部边缘可临时查看）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.hideStatusBar,
                onCheckedChange = { actions.onToggleHideStatusBar(it) }
            )
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun RenameDocSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var title by remember { mutableStateOf(state.docTitle) }
    var subject by remember { mutableStateOf(state.docSubject) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("编辑笔记本信息", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("笔记本标题") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("学科标签") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { state.activeSheet = null }) { Text("取消") }
            Button(onClick = { actions.onRenameNotebook(title.trim(), subject.trim()); state.activeSheet = null }) { Text("保存") }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun LanSyncSheet(state: GeminiWorkspaceState, lanSyncClient: LanSyncClient, actions: GeminiWorkspaceActions) {
    var url by remember { mutableStateOf(lanSyncClient.getServerUrl()) }
    var status by remember { mutableStateOf("可与桌面端 / Homelab Sync 服务双向同步当前笔记本。") }
    val scope = rememberCoroutineScope()
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = GeminiTokens.SheetHorizontalPadding, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(GeminiTokens.SectionSpacing)) {
        state.room?.let { CollabRoomSheet(it) }
        GeminiSectionCard {
        GeminiSectionTitle("多设备同步")
        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("MathBoard Sync HTTPS 地址") }, singleLine = true, shape = GeminiTokens.FieldShape, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilledTonalButton(onClick = {
                status = "正在上传…"
                scope.launch { status = actions.onSyncPush(url) }
            }) { Text("上传当前笔记") }
            FilledTonalButton(onClick = {
                status = "正在拉取…"
                scope.launch { status = actions.onSyncPull(url) }
            }) { Text("拉取云端版本") }
        }
        Text(status, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            Button(onClick = { lanSyncClient.saveServerUrl(url); state.activeSheet = null }) { Text("保存并关闭") }
        }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun TextInsertSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var text by remember(state.editingTextId, state.editingTextInitial) { mutableStateOf(state.editingTextInitial) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (state.editingTextId != null) "编辑文本注释" else "插入文本注释", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text("输入文字内容（支持多行）") },
            minLines = 3,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = { state.editingTextId = null; state.activeSheet = null }) { Text("取消") }
            Button(enabled = text.isNotBlank(), onClick = {
                val editId = state.editingTextId
                val pt = state.textInsertWorldPoint
                state.editingTextId = null
                state.editingTextInitial = ""
                if (editId != null) actions.onUpdateTextCard(editId, text.trim())
                else if (pt != null) actions.onInsertTextAt(pt.first, pt.second, text.trim())
                else actions.onInsertTextCenter(text.trim())
                state.activeSheet = null
            }) { Text(if (state.editingTextId != null) "保存修改" else "插入画布") }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun OcrResultSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val inkColor = MaterialTheme.colorScheme.onSurface.toArgb()
    var editedValue by remember(state.ocrResultLatex, state.ocrResultIsText) { mutableStateOf(state.ocrResultLatex) }
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            if (state.ocrResultIsText) "手写文字识别完成" else "公式识别完成",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        if (!state.ocrResultIsText) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth().height(92.dp)
            ) {
                AndroidView(
                    factory = { ctx -> LiveLatexPreviewView(ctx).apply { textColor = inkColor; latex = editedValue } },
                    update = { v -> v.textColor = inkColor; v.latex = editedValue },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        OutlinedTextField(
            value = editedValue,
            onValueChange = { editedValue = it; state.ocrResultLatex = it },
            label = { Text(if (state.ocrResultIsText) "识别结果（可直接微调）" else "LaTeX 公式（可直接微调）") },
            minLines = 2,
            maxLines = 4,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                enabled = editedValue.isNotBlank(),
                onClick = {
                    val v = editedValue.trim()
                    state.activeSheet = null
                    if (state.ocrResultIsText) actions.onReplaceStrokesWithText(v)
                    else actions.onReplaceStrokesWithFormula(v, state.formulaBgColor)
                },
                modifier = Modifier.weight(1f)
            ) { Text("替换原手写") }
            FilledTonalButton(
                enabled = editedValue.isNotBlank(),
                onClick = {
                    val v = editedValue.trim()
                    state.activeSheet = null
                    if (state.ocrResultIsText) actions.onInsertTextNearStrokes(v)
                    else actions.onInsertFormulaBlocks(v, state.formulaBgColor)
                },
                modifier = Modifier.weight(1f)
            ) { Text(if (state.ocrResultIsText) "插入文本" else "插入新卡片") }
        }
        if (!state.ocrResultIsText) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                OutlinedButton(onClick = {
                    state.formulaInitialLatex = editedValue
                    state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
                }) { Text("进一步编辑") }
                Spacer(Modifier.width(10.dp))
                OutlinedButton(onClick = {
                    val l = editedValue
                    state.activeSheet = null
                    actions.onSendLatexToGeoGebra(l)
                }) { Text("发到 GeoGebra") }
            }
        }
        Spacer(Modifier.height(14.dp))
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
