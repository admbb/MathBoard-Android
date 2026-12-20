package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.Manifest
import android.graphics.Bitmap
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.FormulaCard
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.model.GeoGebraCard
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.NotebookDesign
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.TextCard
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.ui.gemini.AiWindowMode
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceActions
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal class WorkspaceCoordinator : MathBoardCanvasView.Listener, GeminiWorkspaceActions {
    lateinit var host: MainActivity

    override suspend fun bookSummaries() = with(host) { writes.summaries() }
    private var selectionJob: kotlinx.coroutines.Job? = null
    override fun selectBook(id:String, paneIndex:Int?) = with(host) {
        val comparison = uiState.compare
        selectionJob?.cancel()
        selectionJob = lifecycleScope.launch {
            try {
                val opened = listOfNotNull(currentDoc,comparison?.left?.doc,comparison?.right?.doc)
                    .firstOrNull { it.id == id }
                val loaded = opened ?: writes.pending(id) ?: withContext(Dispatchers.IO) { repository.load(id) }
                if (comparison !== uiState.compare) return@launch
                val doc = opened ?: writes.pending(id) ?: loaded
                if (paneIndex == null) onSelectNotebook(doc) else changePane(paneIndex,0,doc,false)
            } catch (e: java.util.concurrent.CancellationException) { throw e }
            catch (e: Exception) { Toast.makeText(host,"无法打开笔记，请检查文件",Toast.LENGTH_SHORT).show() }
        }
    }
    override fun onImportArtwork(cover: Boolean) = with(host) {
        pendingArtDoc = currentDoc.id
        pendingCover = cover
        launchers.importArtwork.launch(arrayOf("image/*", "application/pdf"))
    }

    override fun onDesignChange(design: NotebookDesign) = with(host) {
        val page = currentDoc.currentPage()
        val before = page.artwork
        currentDoc.applyDesign(design)
        writes.request(currentDoc)
        if (page !== currentDoc.currentPage()) loadActivePageIntoCanvas(true)
        else {
            if (before != page.artwork) loadBackground()
            syncUiStateFromDoc()
        }
    }
    override fun toggleCompare() = with(host) {
        if(uiState.room?.running==true) {
            android.widget.Toast.makeText(this,"请先退出协作房间",android.widget.Toast.LENGTH_SHORT).show()
            return@with
        }
        dispatch(WorkspaceEvent.Compare)
    }
    override fun changePane(i:Int, delta:Int, book:NotebookDoc?, lock:Boolean) = with(host) { dispatch(WorkspaceEvent.Pane(i,delta,book,lock)) }
    override fun swapPanes() = with(host) { dispatch(WorkspaceEvent.Swap) }
    override fun copyAcross(whole:Boolean) = with(host) { dispatch(WorkspaceEvent.Copy(whole)) }
    override fun onSelectTool(tool: ToolType) = with(host) { dispatch(WorkspaceEvent.Tool(tool)) }
    override fun onCanvasContact() = with(host) {
        uiState.desk.panel = false
        uiState.activeToolSettingsTarget = null
        uiState.quickWheelSettings = false
        uiState.wheelSettings = false
        if (!uiState.quickWheelPinned) { uiState.quickWheelExpanded = false; uiState.quickWheelSettings = false }
        if (!uiState.wheelPinned) { uiState.wheelExpanded = false; uiState.wheelSettings = false }
        if (uiState.insertOpen && !uiState.insertPinned) uiState.insertOpen = false
        if (uiState.insertWide && !uiState.insertPinned && uiState.activeSheet in setOf(
                WorkspaceSheet.BRUSH_PAPER, WorkspaceSheet.MORE_HUB, WorkspaceSheet.NOTEBOOK)) {
            uiState.activeSheet = null
        }
    }

    override fun onSelectColor(color: Int) = with(host) { selectColor(color) }
    override fun onLassoMode(mode: LassoMode) = with(host) { lassoMode(mode) }
    override fun onChangeWidth(width: Float) = with(host) { changeWidth(width) }
    override fun onChangePenNibStyle(style: PenNibStyle) = with(host) { changePenNibStyle(style) }
    override fun onChangePenPressure(sensitivity: Float) = with(host) { changePenPressure(sensitivity) }
    override fun onChangePencilGrade(grade: PencilGrade) = with(host) { changePencilGrade(grade) }
    override fun onTogglePencilTilt(enabled: Boolean) = with(host) { togglePencilTilt(enabled) }
    override fun onChangeHighlighterWidth(width: Float) = with(host) { changeHighlighterWidth(width) }
    override fun onChangeHighlighterAlpha(alpha: Int) = with(host) { changeHighlighterAlpha(alpha) }
    override fun onStraightHighlighter(enabled: Boolean) = with(host) { straightHighlighter(enabled) }
    override fun onChangeEraserMode(mode: EraserMode) = with(host) { changeEraserMode(mode) }
    override fun onChangeEraserRadius(radius: Float) = with(host) { changeEraserRadius(radius) }
    override fun onToggleEraserHighlighterOnly(enabled: Boolean) = with(host) { toggleEraserHighlighterOnly(enabled) }
    override fun onChangeLaserMode(mode: LaserMode) = with(host) { changeLaserMode(mode) }
    override fun onChangeLaserColor(color: Int) = with(host) { changeLaserColor(color) }
    override fun onChangeLaserRadius(radius: Float) = with(host) { changeLaserRadius(radius) }
    override fun onChangeLaserDuration(durationMs: Int) = with(host) { changeLaserDuration(durationMs) }
    override fun onToggleAutoStraighten(enabled: Boolean) = with(host) { toggleAutoStraighten(enabled) }
    override fun onShapeStyle(dashed: Boolean, filled: Boolean, doubleArrow: Boolean) = with(host) { shapeStyle(dashed, filled, doubleArrow) }
    override fun onClearPageHandwriting() = with(host) { clearPageHandwriting() }
    override fun onToggleStylusOnly(enabled: Boolean) = with(host) { toggleStylusOnly(enabled) }

    override fun onSelectCanvasMode(mode: CanvasMode) = with(host) { selectCanvasMode(mode) }
    override fun onSelectPaperStyle(style: PaperStyle) = with(host) { selectPaperStyle(style) }
    override fun onApplyTemplate() = with(host) { applyTemplate() }
    override fun onSelectPaperTheme(theme: PaperTheme) = with(host) { selectPaperTheme(theme) }
    override fun onUndo() = with(host) { dispatch(WorkspaceEvent.Undo) }
    override fun onRedo() = with(host) { dispatch(WorkspaceEvent.Redo) }
    override fun onResetZoom() = with(host) { resetZoom() }
    override fun onToggleBookmark() = with(host) { toggleBookmark() }
    override fun onNavigatePage(delta: Int) = with(host) { navigatePage(delta) }
    override fun onJumpToPage(idx: Int) = with(host) { jumpToPage(idx) }
    override fun onAddPage() = with(host) { addPage() }
    override fun onPagePull(percent: Int) = with(host) { pagePull(percent) }
    override fun onPullReleased() = with(host) { pullReleased() }
    override fun onDeletePage(idx: Int) = with(host) { deletePage(idx) }

    override fun onToggleGeoGebra() = with(host) {
        if (!uiState.geoGebraOpen) {
            uiState.geoGebraOpen = true
            if (uiState.geoGebraWindowMode == AiWindowMode.MINIMIZED) {
                uiState.geoGebraWindowMode = AiWindowMode.FLOATING
            }
        } else if (uiState.geoGebraWindowMode == AiWindowMode.MINIMIZED) {
            uiState.geoGebraWindowMode = AiWindowMode.FLOATING
        } else {
            uiState.geoGebraOpen = false
        }
    }

    override fun onOpenDynamicGeo() = with(host) { geometryOpen.value = true }
    override fun onToggleFocusMode() = with(host) {
        uiState.focusMode = !uiState.focusMode
    }

    override fun onToggleHideStatusBar(hide: Boolean) = with(host) {
        uiState.hideStatusBar = hide
        settings.general
            .edit()
            .putBoolean("hide_status_bar", hide)
            .apply()
        applySystemBarsVisibility(hide)
    }

    override fun onRunOcr() = with(host) { runOcr() }
    override fun onToggleUseLocalFormulaOcr(useLocal: Boolean) = with(host) { toggleUseLocalFormulaOcr(useLocal) }
    override fun onDownloadLocalFormulaModel() = with(host) { downloadLocalFormulaModel() }
    override fun onCancelLocalFormulaModel() = with(host) { cancelLocalFormulaModel() }
    override fun onDeleteLocalFormulaModel() = with(host) { deleteLocalFormulaModel() }
    override fun onDownloadHandwritingModel() = with(host) { downloadHandwritingModel() }
    override fun onDeleteHandwritingModel() = with(host) { deleteHandwritingModel() }
    override fun onConvertHandwritingToText() = with(host) { convertHandwritingToText() }
    override fun onReplaceStrokesWithFormula(latex: String, bgColor: Int) = with(host) { replaceStrokesWithFormula(latex, bgColor) }
    override fun onReplaceStrokesWithText(text: String) = with(host) { replaceStrokesWithText(text) }
    override fun onInsertTextNearStrokes(text: String) = with(host) { insertTextNearStrokes(text) }

    override fun onScaleSelection(factor: Float) = with(host) { scaleSelection(factor) }
    override fun onDuplicateSelection() = with(host) { duplicateSelection() }
    override fun onDeleteSelection() = with(host) { deleteSelection() }
    override fun onEditSelectedCard() = with(host) { editSelectedCard() }
    override fun onPlaySelectedVideo() = with(host) { playSelectedVideo() }
    override fun onReplaceSelectedVideoCover() = with(host) { replaceSelectedVideoCover() }
    override fun onSendSelectionToGeoGebra() = with(host) { sendSelectionToGeoGebra() }
    override fun onTeachingFormula(latex: String) = host.canvasView.addTeachingFormula(latex)
    override fun onCalculateInk() = host.calculateInk()
    override fun onInsertFormulaBlocks(rawLatex: String, bgColor: Int) = with(host) { insertFormulaBlocks(rawLatex, bgColor) }
    override fun onUpdateFormulaCard(id: String, newLatex: String, bgColor: Int) = with(host) { updateFormulaCard(id, newLatex, bgColor) }
    override fun onSendLatexToGeoGebra(latex: String) = with(host) { sendLatexToGeoGebra(latex) }
    override fun onSaveGraph(card: GraphCard) = with(host) { saveGraph(card) }
    override fun onEditGraph() = with(host) { editGraph() }
    override fun onInsertTextAt(worldX: Float, worldY: Float, text: String) = with(host) { insertTextAt(worldX, worldY, text) }
    override fun onInsertRichNote(text: String) {
        if (host.canvasView.readOnlyReferenceMode || text.isBlank()) return
        onSelectTool(ToolType.LASSO)
        host.canvasView.insertRichNoteCard(text)
    }
    override fun onInsertTextCenter(text: String) = with(host) { insertTextCenter(text) }
    override fun onUpdateTextCard(id: String, newText: String) = with(host) { updateTextCard(id, newText) }

    override fun onPickGalleryImage() = with(host) {
        launchers.importImageLauncher.launch(arrayOf("image/*"))
    }

    override fun onPickLocalVideo() = with(host) {
        launchers.pickLocalVideoLauncher.launch(arrayOf("video/*"))
    }

    override fun onSmartClipboardPaste() = with(host) { smartClipboardPaste() }
    override fun onInsertVideoUrl(url: String, timestamp: String) = with(host) { insertVideoUrl(url, timestamp) }
    override fun onInsertVideoSnapshot(bmp: Bitmap) = with(host) { insertVideoSnapshot(bmp) }
    override fun onOpenExternalUrl(url: String) = with(host) { openExternalUrl(url) }

    override fun onImportPdf() = with(host) { if (splitRow != null) toggleCompare(); launchers.importPdfLauncher.launch(arrayOf("application/pdf")) }
    override fun onExportPdf() = with(host) { launchers.exportPdfLauncher.launch("${currentDoc.title}.pdf") }
    override fun onExportPng() = with(host) { launchers.exportPngLauncher.launch("${currentDoc.title}-P${currentDoc.activePageIndex + 1}.png") }
    override fun onExportMathNote() = with(host) { launchers.exportMathNoteLauncher.launch("${currentDoc.title}.mathnote") }
    override fun onImportMathNote() = with(host) { launchers.importMathNoteLauncher.launch(arrayOf("application/json", "*/*")) }

    override fun onCurrentNotebook(): NotebookDoc = with(host) { currentDoc }

    override fun onSelectNotebook(doc: NotebookDoc) = with(host) { dispatch(WorkspaceEvent.Select(doc)) }
    override fun onCreateNotebook(count: Int) = with(host) { createNotebook(count) }
    override suspend fun onDuplicateNotebook(docId: String) = with(host) { duplicateNotebook(docId) }
    override fun onDeleteNotebook(docId: String) = with(host) { deleteNotebook(docId) }
    override fun onRenameNotebook(title: String, subject: String) = with(host) { renameNotebook(title, subject) }

    override fun onAddQuickColor(color: Int) = with(host) { addQuickColor(color) }
    override fun onRemoveQuickColor(color: Int) = with(host) { removeQuickColor(color) }

    override fun onCaptureCanvasSnapshot(): Bitmap? = with(host) { runCatching { canvasView.captureForAssistant(false) }.getOrNull() }
    override fun onCaptureSelectionSnapshot(): Bitmap? = with(host) { runCatching { canvasView.captureForAssistant(true) }.getOrNull() }

    override fun onRequestMicPermission() = with(host) {
        launchers.micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    override suspend fun onSyncPush(url: String): String = with(host) { syncPush(url) }
    override suspend fun onSyncPull(url: String): String = with(host) { syncPull(url) }
    override fun onImportGgbCard() = with(host) { launchers.pickGgbCard.launch(arrayOf("*/*")) }
    override fun onGeoGebraCardTapped(card: GeoGebraCard) = with(host) { geoGebraCardTapped(card) }
    override fun onDocumentMutated() = with(host) {
        canvasView.invalidatePageContent()
        persistPageEdit()
    }

    override fun onStrokeAppended() = with(host) { persistPageEdit(true) }

    override fun onZoomChanged(zoomPercent: Int) = with(host) {
        uiState.canvasZoom = canvasView.currentZoom
        uiState.zoomPercent = zoomPercent
    }

    override fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean) = with(host) {
        uiState.canUndo = canUndo
        uiState.canRedo = canRedo
    }

    override fun onSelectionChanged(hasSelection: Boolean) = with(host) {
        uiState.hasSelection = hasSelection
        uiState.selectedCardType = if (hasSelection) canvasView.getSelectedCardType() else null
        uiState.hasSelectedHandwriting = hasSelection && canvasView.hasSelectedHandwriting()
    }

    override fun onRequestTextInsert(worldX: Float, worldY: Float) = with(host) {
        uiState.editingTextId = null
        uiState.editingTextInitial = ""
        uiState.textInsertWorldPoint = Pair(worldX, worldY)
        uiState.activeSheet = WorkspaceSheet.TEXT_INSERT
    }

    override fun onFormulaDoubleTapped(card: FormulaCard) = with(host) {
        uiState.editingFormulaId = card.id
        uiState.formulaInitialLatex = card.latex
        uiState.formulaBgColor = card.bgColor
        uiState.activeSheet = WorkspaceSheet.FORMULA_EDITOR
    }

    override fun onTextDoubleTapped(card: TextCard) = with(host) {
        uiState.editingTextId = card.id
        uiState.editingTextInitial = card.text
        uiState.activeSheet = WorkspaceSheet.TEXT_INSERT
    }

    override fun onVideoCardTapped(video: VideoCard) = with(host) {
        uiState.activeVideoCard = video
        if (uiState.videoWindowMode == AiWindowMode.MINIMIZED) {
            uiState.videoWindowMode = AiWindowMode.FLOATING
        }
    }
}
