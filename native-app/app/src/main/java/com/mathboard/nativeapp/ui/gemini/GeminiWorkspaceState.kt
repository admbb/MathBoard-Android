package com.mathboard.nativeapp.ui.gemini

import android.graphics.Color as AndroidColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.EraserMode
import com.mathboard.nativeapp.model.LaserMode
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.PenNibStyle
import com.mathboard.nativeapp.model.PencilGrade
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.VideoCard

enum class WorkspaceSheet {
    INSERT_HUB,
    BRUSH_PAPER,
    NOTEBOOK,
    FORMULA_EDITOR,
    RUST_CALC,
    CALCULATOR,
    VIDEO_INSERT,
    BOOKSHELF,
    PAGE_NAV,
    MORE_HUB,
    RENAME_DOC,
    LAN_SYNC,
    SETTINGS,
    TEXT_INSERT,
    OCR_RESULT
}

class GeminiWorkspaceState : NotebookPanel, CalculatorWindowState, MediaWindowState {
    override fun closeNotebookPanel() { activeSheet = null }

    @androidx.compose.runtime.Composable
    override fun cover(key: String, label: String, modifier: androidx.compose.ui.Modifier) =
        ArtworkPreview(key, label, modifier)

    @androidx.compose.runtime.Composable
    override fun preview(page: com.mathboard.nativeapp.model.NotePage, theme: PaperTheme, index: Int) =
        PagePreview(page, theme, index)

    internal val comparisonDesk = object : ComparisonDesk {
        override val panel get() = desk.panel
        override val fraction get() = desk.fraction
        override fun adjust(value: Float) = desk.adjust(value)
        override fun openReference(folder: Boolean) {
            desk.showNotes = false
            desk.folder = folder
            desk.open = true
            desk.expanded = true
        }
        override fun toggleProjection() { desk.panel = !desk.panel }
    }

    internal var room:com.mathboard.nativeapp.collab.CollabSessionController?=null
    internal var compare by mutableStateOf<SplitCompareState?>(null)
    internal var compareTick by mutableStateOf(0)
    internal val desk = com.mathboard.nativeapp.feature.presentation.Studio()
    internal var wheelPreferencesLoaded = false
    internal var quickWheelPreferencesLoaded = false
    var quickWheelExpanded by mutableStateOf(false)
    var quickWheelPinned by mutableStateOf(false)
    var quickWheelSettings by mutableStateOf(false)
    var wheelExpanded by mutableStateOf(false)
    var wheelPinned by mutableStateOf(false)
    var wheelSettings by mutableStateOf(false)
    var insertOpen by mutableStateOf(false)
    override var insertPinned by mutableStateOf(false)
    override var insertWide by mutableStateOf(false)
    var insertBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var sideSheetBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var topLeftBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var topRightBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var design by mutableStateOf(com.mathboard.nativeapp.model.NotebookDesign())
    var importingArt by mutableStateOf(false)
    var pagePull by mutableIntStateOf(0)
    var docTitle by mutableStateOf("数学笔记本")
    var docSubject by mutableStateOf("数学")
    override var pageIndex by mutableIntStateOf(0)
    var pageCount by mutableIntStateOf(1)
    var isBookmarked by mutableStateOf(false)
    var canvasMode by mutableStateOf(CanvasMode.INFINITE)
    var pageHasArt by mutableStateOf(false)
    var pageIsPdf by mutableStateOf(false)
    var paperStyle by mutableStateOf(PaperStyle.GRID)
    override var paperTheme by mutableStateOf(PaperTheme.WARM_IVORY)

    var activeTool by mutableStateOf(ToolType.PEN)
    var activeColor by mutableIntStateOf(AndroidColor.parseColor("#1C1C1E"))
    var lassoMode by mutableStateOf(LassoMode.FREE)
    var canvasZoom by mutableFloatStateOf(1f)
    var activeWidth by mutableFloatStateOf(3.2f)
    var penNibStyle by mutableStateOf(PenNibStyle.FOUNTAIN)
    var penPressureSensitivity by mutableFloatStateOf(0.85f)
    var pencilGrade by mutableStateOf(PencilGrade.HB)
    var pencilTiltShading by mutableStateOf(true)
    var highlighterAlpha by mutableIntStateOf(92)
    var highlighterWidth by mutableFloatStateOf(18f)
    var eraserMode by mutableStateOf(EraserMode.STROKE)
    var eraserRadius by mutableFloatStateOf(26f)
    var eraserHighlighterOnly by mutableStateOf(false)
    var laserMode by mutableStateOf(LaserMode.TRAIL)
    var laserColor by mutableIntStateOf(AndroidColor.parseColor("#EF4444"))
    var laserDurationMs by mutableIntStateOf(1300)
    var laserRadius by mutableFloatStateOf(15f)
    var highlighterStraight by mutableStateOf(false)
    var shapeDashed by mutableStateOf(false)
    var shapeFilled by mutableStateOf(false)
    var doubleArrow by mutableStateOf(false)
    var lastShape by mutableStateOf(ToolType.ARROW)
    override var geoBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var aiBounds by mutableStateOf<androidx.compose.ui.geometry.Rect?>(null)
    var activeToolSettingsTarget by mutableStateOf<ToolType?>(null)
    var autoStraighten by mutableStateOf(true)
    var stylusOnly by mutableStateOf(true)

    var canUndo by mutableStateOf(false)
    var canRedo by mutableStateOf(false)
    var zoomPercent by mutableIntStateOf(100)
    var hasSelection by mutableStateOf(false)
    var graphToEdit by mutableStateOf<com.mathboard.nativeapp.model.GraphCard?>(null)
    var selectedCardType by mutableStateOf<String?>(null)
    var hasSelectedHandwriting by mutableStateOf(false)
    var focusMode by mutableStateOf(false)
    var hideStatusBar by mutableStateOf(false)
    var useLocalFormulaOcr by mutableStateOf(false)
    var handwritingModelDownloaded by mutableStateOf(false)
    var handwritingModelBusy by mutableStateOf(false)
    var showBookshelfDrawer by mutableStateOf(false)

    // GeoGebra Gemini-style multi-mode popup window
    override var geoGebraOpen by mutableStateOf(false)
    override var geoGebraWindowMode by mutableStateOf(AiWindowMode.FLOATING)
    override var geoGebraMode by mutableStateOf("graphing")

    // In-app Gemini-style floating video player window
    var activeVideoCard by mutableStateOf<VideoCard?>(null)
    var courseOpen by mutableStateOf(false)
    var courseFullscreen by mutableStateOf(false)
    override var videoWindowMode by mutableStateOf(AiWindowMode.FLOATING)

    override var calculatorSeed by mutableStateOf<String?>(null)
    var calculatorGraph by mutableStateOf<String?>(null)
    override fun plotCalc(expression: String) {
        calculatorGraph = expression
        graphToEdit = null
        calculatorWindowMode = AiWindowMode.MINIMIZED
        activeSheet = WorkspaceSheet.RUST_CALC
    }
    override var calculatorVisible by mutableStateOf(false)
    override var calculatorWindowMode by mutableStateOf(AiWindowMode.FLOATING)
    private var sheet by mutableStateOf<WorkspaceSheet?>(null)
    var activeSheet: WorkspaceSheet?
        get() = sheet
        set(value) {
            if (value == WorkspaceSheet.CALCULATOR) {
                sheet = null
                calculatorVisible = true
            } else sheet = value
        }
    var formulaInitialLatex by mutableStateOf("")
    var formulaBgColor by mutableIntStateOf(AndroidColor.TRANSPARENT)
    var editingFormulaId by mutableStateOf<String?>(null)
    var textInsertWorldPoint by mutableStateOf<Pair<Float, Float>?>(null)
    var editingTextId by mutableStateOf<String?>(null)
    var editingTextInitial by mutableStateOf("")
    var ocrResultLatex by mutableStateOf("")
    var ocrResultIsText by mutableStateOf(false)

    var showGeminiAi by mutableStateOf(false)
    var aiInitialIncludeCanvas by mutableStateOf(false)
    var aiWindowMode by mutableStateOf(AiWindowMode.DOCKED_RIGHT)

    val quickColors = mutableStateListOf(
        AndroidColor.parseColor("#1C1C1E"),
        AndroidColor.parseColor("#0B57D0"),
        AndroidColor.parseColor("#C81E1E"),
        AndroidColor.parseColor("#146C43"),
        AndroidColor.parseColor("#7C3AED")
    )

    val isDarkUi: Boolean get() = paperTheme.isDark
}
