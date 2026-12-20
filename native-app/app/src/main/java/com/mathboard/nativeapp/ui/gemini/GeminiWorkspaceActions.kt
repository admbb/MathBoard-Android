package com.mathboard.nativeapp.ui.gemini

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import com.mathboard.nativeapp.model.GraphCard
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
