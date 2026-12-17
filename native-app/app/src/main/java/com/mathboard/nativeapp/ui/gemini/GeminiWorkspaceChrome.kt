package com.mathboard.nativeapp.ui.gemini

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.BorderColor
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Category
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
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
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NearMe
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayCircleOutline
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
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
import com.mathboard.nativeapp.math.MathExpressionEngine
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
import com.mathboard.nativeapp.rust.RustMathCore
import com.mathboard.nativeapp.ui.NotabilityTokens
import kotlinx.coroutines.launch

/**
 * 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All-App Sheets.
 * Floats transparently above the 90Hz pure Kotlin + Rust MathBoardCanvasView.
 */
interface GeminiWorkspaceActions {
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
    fun onClearCurrentPage()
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
    fun onInsertGraphExpressions(exprs: List<String>)
    fun onInsertTextAt(worldX: Float, worldY: Float, text: String)
    fun onInsertTextCenter(text: String)
    fun onUpdateTextCard(id: String, newText: String)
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
    fun onListNotebooks(): List<NotebookDoc>
    fun onCurrentNotebook(): NotebookDoc
    fun onSelectNotebook(doc: NotebookDoc)
    fun onCreateNotebook()
    fun onDuplicateNotebook(docId: String)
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
    GeminiComposeTheme(darkTheme = state.isDarkUi) {
        val isAiFullscreen = (state.showGeminiAi && state.aiWindowMode == AiWindowMode.FULLSCREEN) ||
            (state.geoGebraOpen && state.geoGebraWindowMode == AiWindowMode.FULLSCREEN) ||
            (state.activeVideoCard != null && state.videoWindowMode == AiWindowMode.FULLSCREEN)
        Box(modifier = Modifier.fillMaxSize()) {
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
                GeminiTopBar(state = state, actions = actions)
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

            if (state.activeTool == ToolType.LASSO && !state.focusMode && !isAiFullscreen && !state.hasSelection) {
                Surface(
                    shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shadowElevation = 4.dp, modifier = Modifier.align(Alignment.BottomCenter)
                        .navigationBarsPadding().padding(bottom = 80.dp)
                ) {
                    Row(Modifier.padding(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        LassoMode.entries.forEach { mode ->
                            FilterChip(selected = state.lassoMode == mode, onClick = { actions.onLassoMode(mode) },
                                leadingIcon = { Icon(if (mode == LassoMode.FREE) Icons.Rounded.Gesture else Icons.Rounded.CropSquare,
                                    null, Modifier.size(17.dp)) }, label = { Text(mode.label) })
                        }
                    }
                }
            }

            // 3. Selection Floating Action Pill (Move/Resize hint + Zoom In/Out + AI + GeoGebra + Delete)
            AnimatedVisibility(
                visible = state.hasSelection && !state.focusMode && !isAiFullscreen,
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
                        if (state.selectedCardType == "video") {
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

            // 4. Bottom Floating Gemini Tool Dock (with direct Arrow, Hand/Move, and prominent '+' Insert!)
            AnimatedVisibility(
                visible = !state.focusMode && !isAiFullscreen,
                enter = fadeIn() + slideInVertically { it },
                exit = fadeOut() + slideOutVertically { it },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 12.dp)
            ) {
                GeminiBottomToolDock(state = state, actions = actions)
            }

            // 5. All Material 3 ModalBottomSheets (Unified Android Gemini Interaction)
            val currentSheet = state.activeSheet
            if (currentSheet != null && !isAiFullscreen) {
                ModalBottomSheet(
                    onDismissRequest = { state.activeSheet = null },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ) {
                    Box(modifier = Modifier.imePadding()) {
                        when (currentSheet) {
                            WorkspaceSheet.INSERT_HUB -> InsertHubSheet(state, actions)
                            WorkspaceSheet.SHAPES -> ShapesSheet(state, actions)
                            WorkspaceSheet.BRUSH_PAPER -> BrushPaperSheet(state, actions)
                            WorkspaceSheet.FORMULA_EDITOR -> FormulaEditorSheet(state, actions)
                            WorkspaceSheet.RUST_CALC -> RustCalcSheet(state, actions)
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
                }
            }

            // 5.5. Tool-Specific Nib / Eraser / Laser Settings ModalBottomSheet (Tap selected pen again!)
            val settingsTool = state.activeToolSettingsTarget
            if (settingsTool != null && !isAiFullscreen) {
                ModalBottomSheet(
                    onDismissRequest = { state.activeToolSettingsTarget = null },
                    sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ) {
                    ToolSettingsSheet(
                        tool = settingsTool,
                        state = state,
                        actions = actions,
                        onDismiss = { state.activeToolSettingsTarget = null }
                    )
                }
            }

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
        onDispose { persistBounds() }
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
private fun GeminiTopBar(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left Gemini Pill: Bookshelf + Notebook Title + Subject
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = { state.showBookshelfDrawer = !state.showBookshelfDrawer },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = "书架", modifier = Modifier.size(19.dp))
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { state.activeSheet = WorkspaceSheet.RENAME_DOC }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = state.docTitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 180.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = state.docSubject,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        // Center Gemini Pill: Infinite / A4 + Page Indicator + Zoom
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                ModePillTab("无限", state.canvasMode == CanvasMode.INFINITE) {
                    actions.onSelectCanvasMode(CanvasMode.INFINITE)
                }
                ModePillTab("A4", state.canvasMode == CanvasMode.A4_PAGED) {
                    actions.onSelectCanvasMode(CanvasMode.A4_PAGED)
                }
                Spacer(Modifier.width(4.dp))
                IconButton(onClick = { actions.onNavigatePage(-1) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "上一页", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = "${state.pageIndex + 1}/${state.pageCount}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { state.activeSheet = WorkspaceSheet.PAGE_NAV }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
                IconButton(onClick = { actions.onNavigatePage(1) }, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "下一页", modifier = Modifier.size(18.dp))
                }
                Text(
                    text = "${state.zoomPercent}%",
                    fontSize = 11.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { actions.onResetZoom() }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }

        // Right Gemini Pill: AGSL Orca AI + Offline GeoGebra + Bookmark + More
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f),
            tonalElevation = 3.dp,
            shadowElevation = 4.dp,
            modifier = Modifier.border(0.8.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                // Signature Android Gemini Sparkle AI Pill (icon-forward "AI")
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .geminiAuroraBorder(active = true, cornerRadius = 20.dp, strokeWidth = 1.4.dp)
                        .clickable {
                            if (state.showGeminiAi) {
                                if (state.aiWindowMode == AiWindowMode.MINIMIZED) {
                                    state.aiWindowMode = AiWindowMode.FLOATING
                                } else {
                                    state.showGeminiAi = false
                                }
                            } else {
                                state.aiInitialIncludeCanvas = false
                                if (state.aiWindowMode == AiWindowMode.MINIMIZED) {
                                    state.aiWindowMode = AiWindowMode.DOCKED_RIGHT
                                }
                                state.showGeminiAi = true
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        GeminiSparkleIcon(size = 18.dp)
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "AI",
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }

                // Offline GeoGebra Toggle Pill
                Surface(
                    shape = CircleShape,
                    color = if (state.geoGebraOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.clip(CircleShape).clickable { actions.onToggleGeoGebra() }
                ) {
                    Text(
                        text = "GeoGebra",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (state.geoGebraOpen) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                IconButton(onClick = { actions.onToggleBookmark() }, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = if (state.isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                        contentDescription = "书签",
                        tint = if (state.isBookmarked) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp)
                    )
                }
                IconButton(onClick = { state.activeSheet = WorkspaceSheet.MORE_HUB }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "更多", modifier = Modifier.size(19.dp))
                }
            }
        }
    }
}

@Composable
private fun ModePillTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun GeminiBottomToolDock(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val isShapeActive = state.activeTool in setOf(ToolType.LINE, ToolType.RECT, ToolType.OVAL, ToolType.TRIANGLE, ToolType.AXES)
    Surface(
        shape = RoundedCornerShape(30.dp),
        color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.96f),
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        modifier = Modifier.border(0.9.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(30.dp))
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            // Undo / Redo
            DockIconBtn(Icons.AutoMirrored.Rounded.Undo, "撤销", enabled = state.canUndo) { actions.onUndo() }
            DockIconBtn(Icons.AutoMirrored.Rounded.Redo, "重做", enabled = state.canRedo) { actions.onRedo() }

            DockSeparator()

            // Custom Vector Pen / Pencil / Highlighter / Eraser / Laser Tools
            // Tap once to select; tap again when selected to open Nib / Eraser / Laser settings!
            val activeInk = Color(state.activeColor)
            val onPrimaryTint = MaterialTheme.colorScheme.onPrimaryContainer
            val normalTint = MaterialTheme.colorScheme.onSurfaceVariant

            CustomDockToolPill(
                label = "钢笔",
                selected = state.activeTool == ToolType.PEN,
                icon = { sel -> FountainPenIcon(inkColor = activeInk, tint = if (sel) onPrimaryTint else normalTint) }
            ) {
                if (state.activeTool == ToolType.PEN) state.activeToolSettingsTarget = ToolType.PEN
                else actions.onSelectTool(ToolType.PEN)
            }
            CustomDockToolPill(
                label = "铅笔",
                selected = state.activeTool == ToolType.PENCIL,
                icon = { sel -> WoodPencilIcon(inkColor = activeInk, tint = if (sel) onPrimaryTint else normalTint) }
            ) {
                if (state.activeTool == ToolType.PENCIL) state.activeToolSettingsTarget = ToolType.PENCIL
                else actions.onSelectTool(ToolType.PENCIL)
            }
            CustomDockToolPill(
                label = "荧光笔",
                selected = state.activeTool == ToolType.HIGHLIGHTER,
                icon = { sel -> HighlighterPenIcon(inkColor = activeInk, tint = if (sel) onPrimaryTint else normalTint) }
            ) {
                if (state.activeTool == ToolType.HIGHLIGHTER) state.activeToolSettingsTarget = ToolType.HIGHLIGHTER
                else actions.onSelectTool(ToolType.HIGHLIGHTER)
            }
            CustomDockToolPill(
                label = "橡皮",
                selected = state.activeTool == ToolType.ERASER,
                icon = { sel -> EraserToolIcon(tint = if (sel) onPrimaryTint else normalTint) }
            ) {
                if (state.activeTool == ToolType.ERASER) state.activeToolSettingsTarget = ToolType.ERASER
                else actions.onSelectTool(ToolType.ERASER)
            }
            CustomDockToolPill(
                label = "激光笔",
                selected = state.activeTool == ToolType.LASER,
                icon = { sel -> LaserPointerIcon(laserColor = Color(state.laserColor), tint = if (sel) onPrimaryTint else normalTint) }
            ) {
                if (state.activeTool == ToolType.LASER) state.activeToolSettingsTarget = ToolType.LASER
                else actions.onSelectTool(ToolType.LASER)
            }

            // Direct Arrow tool + Shapes drawer!
            DockToolPill(Icons.AutoMirrored.Rounded.ArrowForward, "箭头", state.activeTool == ToolType.ARROW) {
                actions.onSelectTool(ToolType.ARROW)
            }
            DockToolPill(Icons.Rounded.Category, "图形", isShapeActive) {
                state.activeSheet = WorkspaceSheet.SHAPES
            }

            DockSeparator()

            // Pointer (Select / Move / Resize Cards!) + Hand (Pure Canvas Pan!) + Lasso + Text
            DockToolPill(Icons.Rounded.NearMe, "选择", state.activeTool == ToolType.POINTER, showCheck = true) {
                actions.onSelectTool(ToolType.POINTER)
            }
            DockToolPill(Icons.Rounded.PanTool, "抓手", state.activeTool == ToolType.HAND, showCheck = true) {
                actions.onSelectTool(ToolType.HAND)
            }
            DockToolPill(if (state.lassoMode == LassoMode.FREE) Icons.Rounded.Gesture else Icons.Rounded.CropSquare,
                state.lassoMode.label, state.activeTool == ToolType.LASSO, showCheck = false) {
                if (state.activeTool == ToolType.LASSO) actions.onLassoMode(
                    if (state.lassoMode == LassoMode.FREE) LassoMode.RECTANGLE else LassoMode.FREE
                ) else actions.onSelectTool(ToolType.LASSO)
            }
            DockToolPill(Icons.Rounded.TextFields, "文本", state.activeTool == ToolType.TEXT, showCheck = true) {
                actions.onSelectTool(ToolType.TEXT)
            }

            DockSeparator()

            // Quick Color Dots with Notability-style white checkmark + Brush/Paper Sheet
            state.quickColors.forEach { c ->
                val selected = c == state.activeColor
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .border(
                            width = if (selected) 2.2.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                            shape = CircleShape
                        )
                        .padding(3.dp)
                        .clickable { actions.onSelectColor(c) },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(Color(c))
                    )
                    if (selected) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = "已选中颜色",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }

            DockIconBtn(Icons.Rounded.Tune, "笔触与纸张") {
                state.activeSheet = WorkspaceSheet.BRUSH_PAPER
            }

            DockSeparator()

            // Prominent Gemini Primary '+' Insert Button (Images, Videos, Formulas, PDF, Rust Calc!)
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.clip(CircleShape).clickable { state.activeSheet = WorkspaceSheet.INSERT_HUB }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "插入", tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(
                        text = "插入",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }
    }
}

@Composable
private fun DockIconBtn(icon: ImageVector, desc: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(36.dp)
            .alpha(if (enabled) 1f else 0.35f)
    ) {
        Icon(icon, contentDescription = desc, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun CustomDockToolPill(
    label: String,
    selected: Boolean,
    icon: @Composable (Boolean) -> Unit,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (selected) 10.dp else 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.BottomEnd) {
                icon(selected)
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已选中",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                }
            }
            AnimatedVisibility(visible = selected) {
                Text(
                    text = "$label ▾",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(start = 5.dp)
                )
            }
        }
    }
}

@Composable
private fun DockToolPill(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    showCheck: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = if (selected) 10.dp else 8.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp)
            )
            AnimatedVisibility(visible = selected) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = label,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(start = 4.dp)
                    )
                    if (showCheck) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "已选中",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(start = 3.dp)
                                .size(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DockSeparator() {
    Box(
        modifier = Modifier
            .padding(horizontal = 4.dp)
            .width(1.dp)
            .height(22.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

// =========================================================================
// Unified Android Gemini Material 3 ModalBottomSheets
// =========================================================================

@Composable
private fun InsertHubSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("插入到画布", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Text(
            "插入后切换到底部「移动」工具，点击任意公式、图片或视频卡片即可拖动位置，拖动右下角蓝点可自由缩放。",
            fontSize = 12.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.Image, "插入图片", "相册多选高清图", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onPickGalleryImage()
            }
            GeminiActionCard(Icons.Rounded.PlayCircleOutline, "视频笔记卡片", "本地视频 / B站 / YouTube", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.VIDEO_INSERT
            }
            GeminiActionCard(Icons.Rounded.ContentCopy, "剪贴板粘贴", "自动识 LaTeX/视频/图", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onSmartClipboardPaste()
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.Functions, "LaTeX 公式", "KaTeX 透明/彩色背景", Modifier.weight(1f)) {
                state.editingFormulaId = null; state.formulaInitialLatex = ""; state.activeSheet = WorkspaceSheet.FORMULA_EDITOR
            }
            GeminiActionCard(Icons.Rounded.Calculate, "Rust 计算绘图", "求导 / 积分 / 矢量图", Modifier.weight(1f)) {
                state.activeSheet = WorkspaceSheet.RUST_CALC
            }
            GeminiActionCard(Icons.Rounded.TextFields, "文本注释", "点击画布放置文字", Modifier.weight(1f)) {
                state.editingTextId = null; state.editingTextInitial = ""; state.activeSheet = null; actions.onSelectTool(ToolType.TEXT)
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.PictureAsPdf, "导入 PDF 讲义", "分页批注导出", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onImportPdf()
            }
            GeminiActionCard(Icons.Rounded.ShowChart, "离线 GeoGebra", "悬浮/分屏 2D/3D", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onToggleGeoGebra()
            }
            GeminiActionCard(Icons.Rounded.AutoStories, "手写转公式", "离线小模型 / 在线 AI", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onRunOcr()
            }
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GeminiActionCard(Icons.Rounded.TextFields, "手写转文字", "ML Kit 离线秒转", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onConvertHandwritingToText()
            }
            GeminiActionCard(Icons.Rounded.Brush, "原生动态几何", "90Hz 参数滑块演示", Modifier.weight(1f)) {
                state.activeSheet = null; actions.onOpenDynamicGeo()
            }
            Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun ShapesSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val shapes = listOf(
        Triple(ToolType.ARROW, Icons.AutoMirrored.Rounded.ArrowForward, "箭头（向量/标注）"),
        Triple(ToolType.LINE, Icons.Rounded.Remove, "直线段"),
        Triple(ToolType.RECT, Icons.Rounded.CropSquare, "矩形"),
        Triple(ToolType.OVAL, Icons.Rounded.Circle, "圆 / 椭圆"),
        Triple(ToolType.TRIANGLE, Icons.Rounded.ChangeHistory, "三角形"),
        Triple(ToolType.AXES, Icons.Rounded.GridOn, "直角坐标系")
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("箭头与几何图形", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        shapes.chunked(3).forEach { row ->
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { (tool, icon, label) ->
                    val active = state.activeTool == tool
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(18.dp))
                            .clickable {
                                actions.onSelectTool(tool)
                                state.activeSheet = null
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 16.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(label, fontSize = 12.5.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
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
        Text("笔触与纸张", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)

        val tool = when (state.activeTool) {
            ToolType.PENCIL, ToolType.HIGHLIGHTER, ToolType.ERASER -> state.activeTool
            else -> ToolType.PEN
        }
        LiveToolPreview(tool, state, actions)
        val erasing = tool == ToolType.ERASER
        val marker = tool == ToolType.HIGHLIGHTER
        val value = if (erasing) state.eraserRadius * 2 else if (marker) state.highlighterWidth else state.activeWidth
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(if (erasing) "橡皮直径" else "${tool.label}粗细", fontSize = 13.sp)
            Slider(value, { when {
                erasing -> actions.onChangeEraserRadius(it / 2)
                marker -> actions.onChangeHighlighterWidth(it)
                else -> actions.onChangeWidth(it)
            } }, Modifier.weight(1f), valueRange = if (erasing) 24f..128f else if (marker) 10f..40f else 1f..16f)
            Text("${"%.1f".format(value)} px", fontSize = 13.sp)
        }

        // Curated swatches with Notability-style white checkmark + quick-slot management
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(NotabilityTokens.curatedSwatches) { _, c ->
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
            Text("Rust 自动拉直直线", fontSize = 14.5.sp)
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
                    selected = state.paperStyle == ps,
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
private fun RustCalcSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    var expr by remember { mutableStateOf("x^2 - 2*x - 3") }
    var aStr by remember { mutableStateOf("0") }
    var bStr by remember { mutableStateOf("3") }
    var resultText by remember { mutableStateOf(RustMathCore.engineInfo()) }
    var lastLatex by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text("Rust 符号计算与函数绘图", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = expr,
            onValueChange = { expr = it },
            label = { Text("函数表达式 f(x)（多曲线用逗号分隔）") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedTextField(value = aStr, onValueChange = { aStr = it }, label = { Text("积分下限 a") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f))
            OutlinedTextField(value = bStr, onValueChange = { bStr = it }, label = { Text("积分上限 b") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f))
        }
        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                val list = expr.split(",", "，").map { it.trim() }.filter { it.isNotEmpty() }
                if (list.isNotEmpty()) {
                    actions.onInsertGraphExpressions(list)
                    resultText = "已插入原生矢量函数图像：y = ${list.joinToString(", ")}"
                }
            }) { Text("绘制矢量图") }
            FilledTonalButton(onClick = {
                RustMathCore.derivative(expr.trim()).onSuccess { d ->
                    lastLatex = "\\frac{d}{dx}($expr) = $d"
                    resultText = "f'(x) = $d"
                }.onFailure { resultText = "求导失败：${it.message}" }
            }) { Text("符号求导") }
            FilledTonalButton(onClick = {
                val a = aStr.toDoubleOrNull() ?: 0.0
                val b = bStr.toDoubleOrNull() ?: 1.0
                RustMathCore.definiteIntegral(expr.trim(), a, b).onSuccess { area ->
                    val s = MathExpressionEngine.formatNumber(area)
                    lastLatex = "\\int_{$a}^{$b} ($expr)\\,dx \\approx $s"
                    resultText = "∫[$a, $b] = $s"
                }.onFailure { resultText = "积分失败：${it.message}" }
            }) { Text("定积分") }
            FilledTonalButton(onClick = {
                RustMathCore.solveRoots(expr.trim()).onSuccess { roots ->
                    if (roots.isEmpty()) { resultText = "未找到实数根"; lastLatex = null }
                    else {
                        val f = roots.joinToString(", ") { MathExpressionEngine.formatNumber(it) }
                        lastLatex = "$expr = 0 \\Rightarrow x \\in \\{$f\\}"
                        resultText = "实数根：x = $f"
                    }
                }.onFailure { resultText = "求根失败：${it.message}" }
            }) { Text("求零点") }
        }
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(resultText, fontSize = 13.5.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(14.dp))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            OutlinedButton(onClick = {
                if (expr.isNotBlank()) { state.activeSheet = null; actions.onSendLatexToGeoGebra(expr.trim()) }
            }) { Text("发到 GeoGebra") }
            Spacer(Modifier.width(10.dp))
            Button(enabled = lastLatex != null, onClick = {
                lastLatex?.let { actions.onInsertFormulaBlocks(it) }
                state.activeSheet = null
            }) { Text("插入结果为公式") }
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
        Text("支持从平板本地导入 MP4/MOV/MKV 视频，或粘贴 B 站 / YouTube 链接，插入后轻点即可悬浮边看边记。", fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(
            onClick = {
                state.activeSheet = null
                actions.onPickLocalVideo()
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("从平板选择本地视频文件（MP4 / MOV / MKV）", fontWeight = FontWeight.SemiBold)
        }
        HorizontalDivider()
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("粘贴 B 站 BV 号 / 链接 或 YouTube 链接") },
            singleLine = true,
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
private fun BookshelfSheet(
    state: GeminiWorkspaceState,
    actions: GeminiWorkspaceActions,
    onDismissDrawer: (() -> Unit)? = null
) {
    val closeShelf = {
        onDismissDrawer?.invoke()
        state.activeSheet = null
    }
    var query by remember { mutableStateOf("") }
    var refreshTick by remember { mutableStateOf(0) }
    val docs = remember(refreshTick) { actions.onListNotebooks() }
    val currentId = actions.onCurrentNotebook().id
    val filtered = docs.filter {
        query.isBlank() || it.title.contains(query, ignoreCase = true) || it.subject.contains(query, ignoreCase = true)
    }
    val accents = listOf(Color(0xFF0B57D0), Color(0xFF146C43), Color(0xFF7C3AED), Color(0xFFD97706), Color(0xFFC81E1E))

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("共 ${docs.size} 本笔记本", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = {
                actions.onCreateNotebook()
                closeShelf()
            }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("新建笔记本")
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            label = { Text("搜索笔记本标题或学科…") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth()
        )
        filtered.forEachIndexed { idx, doc ->
            val active = doc.id == currentId
            val accent = accents[idx % accents.size]
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        actions.onSelectNotebook(doc)
                        closeShelf()
                    }
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(width = 6.dp, height = 18.dp).clip(CircleShape).background(accent))
                        Spacer(Modifier.width(8.dp))
                        Text(doc.subject, fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold, color = accent, modifier = Modifier.weight(1f))
                        if (active) Text("当前", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(doc.title, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${doc.pages.size} 页", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = { actions.onDuplicateNotebook(doc.id); refreshTick++ },
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                        ) { Text("复制", fontSize = 12.sp) }
                        if (docs.size > 1 && !active) {
                            TextButton(
                                onClick = { actions.onDeleteNotebook(doc.id); refreshTick++ },
                                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
                            ) { Text("删除", color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun PageNavSheet(state: GeminiWorkspaceState, actions: GeminiWorkspaceActions) {
    val doc = actions.onCurrentNotebook()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("页面导览（共 ${doc.pages.size} 页）", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Button(onClick = { actions.onAddPage(); state.activeSheet = null }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(4.dp))
                Text("新增一页")
            }
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            itemsIndexed(doc.pages) { idx, page ->
                val isCur = idx == state.pageIndex
                val thumb = remember(page.id, page.strokes.size, page.formulas.size, page.images.size, state.paperTheme) {
                    val bmp = Bitmap.createBitmap(160, 226, Bitmap.Config.ARGB_8888)
                    val c = AndroidCanvas(bmp)
                    c.scale(160f / MathBoardCanvasView.A4_WIDTH, 226f / MathBoardCanvasView.A4_HEIGHT)
                    MathBoardCanvasView.renderPageToCanvas(c, page, state.paperTheme, null, drawA4Bounds = true)
                    bmp
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (isCur) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .width(132.dp)
                        .border(if (isCur) 2.dp else 1.dp, if (isCur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                        .clickable { actions.onJumpToPage(idx); state.activeSheet = null }
                ) {
                    Column(modifier = Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Image(
                            bitmap = thumb.asImageBitmap(),
                            contentDescription = "第 ${idx + 1} 页",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.height(150.dp).fillMaxWidth().clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("第 ${idx + 1} 页", fontSize = 12.sp, fontWeight = if (isCur) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.weight(1f))
                            if (doc.pages.size > 1) {
                                IconButton(onClick = { actions.onDeletePage(idx) }, modifier = Modifier.size(26.dp)) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "删页", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                }
            }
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
        Text("导出、同步与偏好", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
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
            GeminiActionCard(Icons.Rounded.CloudSync, "多设备同步", "Homelab Sync", Modifier.weight(1f)) {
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
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("多设备同步", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(value = url, onValueChange = { url = it }, label = { Text("MathBoard Sync HTTPS 地址") }, singleLine = true, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth())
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
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun SettingsSheet(
    state: GeminiWorkspaceState,
    ocrClient: OnlineOcrClient,
    localOcrEngine: LocalFormulaOcrEngine,
    orcaLanClient: OrcaLanRpcClient,
    actions: GeminiWorkspaceActions
) {
    var provider by remember { mutableStateOf(ocrClient.getProvider()) }
    var apiKey by remember(provider) { mutableStateOf("") }
    var model by remember(provider) { mutableStateOf(ocrClient.getModel(provider)) }
    val localOcrStatus by localOcrEngine.status.collectAsState()
    LaunchedEffect(Unit) { localOcrEngine.refreshStatus() }

    val initialLan = remember { orcaLanClient.getConfig() }
    var pairCodeInput by remember { mutableStateOf("") }
    var lanHost by remember { mutableStateOf(initialLan.host) }
    var lanPort by remember { mutableStateOf(initialLan.port.toString()) }
    var lanToken by remember { mutableStateOf(initialLan.deviceToken) }
    var lanPubKey by remember { mutableStateOf(initialLan.serverPublicKeyB64) }
    var lanAgent by remember { mutableStateOf(initialLan.preferredAgent) }
    var lanWorktree by remember { mutableStateOf(initialLan.preferredWorktree) }
    var catalog by remember(lanHost, lanPort, lanToken, lanPubKey) { mutableStateOf<OrcaLanRpcClient.HostCatalog?>(null) }
    val cfg = OrcaLanRpcClient.LanConfig(lanHost.trim(), lanPort.toIntOrNull() ?: 0,
        lanToken.trim(), lanPubKey.trim(), lanAgent.trim(), lanWorktree.trim())
    var lanStatusMsg by remember(lanHost, lanPort, lanToken, lanPubKey) { mutableStateOf(if (initialLan.isConfigured && cfg == initialLan) "已配置：${initialLan.wsUrl}" else "支持粘贴桌面端 orca://pair?code=... 一键配对，或手动填写局域网 IP。") }
    var lanTesting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("显示与书写偏好", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(
            modifier = Modifier.fillMaxWidth(),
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
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("手绘图形停顿规整（Hold-to-Snap）", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("画完直线/圆/椭圆/三角形/矩形后停顿 0.35 秒自动规整", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.autoStraighten,
                onCheckedChange = { actions.onToggleAutoStraighten(it) }
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("隐藏顶部系统状态栏", fontSize = 14.5.sp, fontWeight = FontWeight.Medium)
                Text("隐藏时间、电量与状态图标（下滑顶部可临时查看）", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(
                checked = state.hideStatusBar,
                onCheckedChange = { actions.onToggleHideStatusBar(it) }
            )
        }

        HorizontalDivider()

        Text("离线小模型管理（按需下载，不占安装包）", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FilterChip(
                selected = !state.useLocalFormulaOcr,
                onClick = { actions.onToggleUseLocalFormulaOcr(false) },
                label = { Text("在线公式 OCR（默认）") }
            )
            FilterChip(
                selected = state.useLocalFormulaOcr,
                onClick = { actions.onToggleUseLocalFormulaOcr(true) },
                label = { Text("本地公式小模型（离线）") }
            )
        }

        if (!state.useLocalFormulaOcr) {
            val vision = ocrClient.visionProvider()
            Text("在线识别服务 · " + (OnlineOcrClient.onlineProviders[vision] ?: "待配置视觉模型"), fontSize = 12.sp)
        }

        // Local ONNX Formula OCR Model Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("离线公式小模型 (Pix2Text-MFR)", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    val badgeText = when (localOcrStatus.state) {
                        LocalFormulaOcrEngine.ModelState.INSTALLED -> "已下载 · ${"%.1f".format(localOcrStatus.sizeBytes / 1048576f)} MB"
                        LocalFormulaOcrEngine.ModelState.DOWNLOADING -> "下载中 ${localOcrStatus.progressPercent}%"
                        LocalFormulaOcrEngine.ModelState.ERROR -> "下载失败"
                        LocalFormulaOcrEngine.ModelState.NOT_INSTALLED -> "未下载 (~112 MB)"
                    }
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(badgeText, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
                if (localOcrStatus.message.isNotBlank()) {
                    Text(localOcrStatus.message, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (localOcrStatus.state == LocalFormulaOcrEngine.ModelState.DOWNLOADING) {
                    LinearProgressIndicator(
                        progress = { localOcrStatus.progressPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedButton(onClick = { actions.onCancelLocalFormulaModel() }) { Text("取消下载") }
                } else if (localOcrStatus.state == LocalFormulaOcrEngine.ModelState.INSTALLED) {
                    OutlinedButton(onClick = { actions.onDeleteLocalFormulaModel() }) {
                        Text("删除模型释放空间", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Button(onClick = { actions.onDownloadLocalFormulaModel() }) { Text("下载离线公式小模型") }
                }
            }
        }

        // Local ML Kit Chinese Handwriting-to-Text Model Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("离线手写转文字 (ML Kit 中文)", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, modifier = Modifier.weight(1f))
                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(
                            if (state.handwritingModelBusy) "处理中…"
                            else if (state.handwritingModelDownloaded) "已下载 (~18 MB)"
                            else "未下载 (~18 MB)",
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                }
                Text("直接识别 S Pen 笔迹点阵，离线 < 100ms 转为印刷文本卡片。", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.handwritingModelDownloaded) {
                    OutlinedButton(enabled = !state.handwritingModelBusy, onClick = { actions.onDeleteHandwritingModel() }) {
                        Text("删除手写模型", color = MaterialTheme.colorScheme.error)
                    }
                } else {
                    Button(enabled = !state.handwritingModelBusy, onClick = { actions.onDownloadHandwritingModel() }) {
                        Text(if (state.handwritingModelBusy) "正在下载…" else "下载离线手写模型")
                    }
                }
            }
        }

        HorizontalDivider()

        Text("在线 AI 与局域网 Orca", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            (OnlineOcrClient.onlineProviders + ("orca_lan" to "Orca 直连")).forEach { (key, name) ->
                FilterChip(selected = provider == key, onClick = { provider = key }, label = { Text(name) })
            }
        }
        if (provider != "orca_lan") {
            if (!ocrClient.secureStorageAvailable) {
                Text("系统加密存储不可用，请解锁设备后重启应用。原有配置已保留。", color = MaterialTheme.colorScheme.error)
            }
            val savedKey = ocrClient.getApiKey(provider).isNotBlank()
            Text(ocrClient.getBaseUrl(provider), fontSize = 12.sp)
            OutlinedTextField(
                value = apiKey, onValueChange = { apiKey = it },
                label = { Text(if (savedKey) "API Key 已保存，留空保留" else "输入 API Key") },
                visualTransformation = PasswordVisualTransformation(), singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            if (provider == "deepseek") {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    mapOf("deepseek-flash" to "Flash · 图文", "deepseek-v4-pro" to "Pro · 文字").forEach { (id, name) ->
                        FilterChip(selected = model == id, onClick = { model = id }, label = { Text(name) })
                    }
                }
            }
            OutlinedTextField(
                value = model, onValueChange = { model = it },
                label = { Text("模型 ID（留空恢复默认）") },
                placeholder = { Text(OnlineOcrClient.defaultModelFor(provider)) },
                singleLine = true, modifier = Modifier.fillMaxWidth()
            )
            Button(enabled = ocrClient.secureStorageAvailable && (savedKey || apiKey.isNotBlank()), onClick = {
                ocrClient.saveSettings(provider, apiKey, model)
                state.activeSheet = null
            }) { Text("保存并设为默认 AI") }
        } else {
            Text("局域网直连 · 端到端加密", style = MaterialTheme.typography.titleMedium)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(lanStatusMsg, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = pairCodeInput,
                        visualTransformation = PasswordVisualTransformation(),
                        onValueChange = { pairCodeInput = it },
                        label = { Text("粘贴 Orca 配对码（orca://pair?code=...）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = pairCodeInput.isNotBlank(),
                            onClick = {
                                runCatching { OrcaLanRpcClient.parsePairingOffer(pairCodeInput) ?: error("无效的 Orca 配对码") }
                                    .onSuccess { offer ->
                                        lanHost = offer.host
                                        lanPort = offer.port.toString()
                                        lanToken = offer.deviceToken
                                        lanPubKey = offer.publicKeyB64
                                        lanAgent = ""
                                        lanWorktree = ""
                                        pairCodeInput = ""
                                        lanStatusMsg = "配对码解析成功：ws://${offer.host}:${offer.port}（若电脑返回 127.0.0.1 请改填局域网 IP）"
                                    }
                                    .onFailure { err ->
                                        lanStatusMsg = err.message ?: "配对码解析失败"
                                    }
                            }
                        ) { Text("解析配对码") }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = lanHost,
                            onValueChange = { lanHost = it },
                            label = { Text("局域网 IP") },
                            placeholder = { Text("192.168.x.x") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(2f)
                        )
                        OutlinedTextField(
                            value = lanPort,
                            onValueChange = { lanPort = it.filter { ch -> ch.isDigit() }.take(5) },
                            label = { Text("端口") },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    OutlinedTextField(
                        value = lanToken,
                        onValueChange = { lanToken = it },
                        label = { Text("设备 Token (deviceToken)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lanPubKey,
                        onValueChange = { lanPubKey = it },
                        label = { Text("服务端 Curve25519 公钥 (Base64)") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lanAgent,
                        onValueChange = { lanAgent = it },
                        label = { Text("目标 Agent（留空自动发现，如 claude / codex）") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lanWorktree, onValueChange = { lanWorktree = it },
                        label = { Text("目标工作区 ID（留空自动选择）") },
                        singleLine = true, modifier = Modifier.fillMaxWidth()
                    )
                    catalog?.let { host ->
                        Text("点选 Agent 和工作区，再次点击取消选择", fontSize = 12.sp)
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            host.agents.forEach { id ->
                                FilterChip(selected = id == lanAgent, onClick = { lanAgent = if (lanAgent == id) "" else id },
                                    label = { Text(id) })
                            }
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            host.worktrees.forEach { id ->
                                FilterChip(selected = id == lanWorktree, onClick = { lanWorktree = if (lanWorktree == id) "" else id },
                                    label = { Text(id) })
                            }
                        }
                    }
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = cfg.isConfigured && !lanTesting, onClick = {
                            lanTesting = true
                            catalog = null
                            lanStatusMsg = "正在连接 ${cfg.wsUrl}…"
                            scope.launch {
                                try {
                                    val host = orcaLanClient.fetchHostCatalog(cfg)
                                    catalog = host
                                    lanStatusMsg = host.summary
                                } catch (e: Exception) {
                                    lanStatusMsg = "连接失败：${e.message}"
                                } finally {
                                    lanTesting = false
                                }
                            }
                        }) { Text(if (lanTesting) "连接中…" else "测试并获取列表") }
                        Button(enabled = cfg.isConfigured && !lanTesting, onClick = {
                            orcaLanClient.saveConfig(cfg)
                            ocrClient.setActiveProvider("orca_lan")
                            state.activeSheet = null
                        }) { Text("保存并启用 Orca") }
                    }
                }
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
private fun GeminiActionCard(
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
