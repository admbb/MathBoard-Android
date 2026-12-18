package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.model.snapshot
import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AndroidColor
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.util.Base64
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import com.mathboard.nativeapp.ink.HandwritingToTextEngine
import com.mathboard.nativeapp.math.NativeMathRenderer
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
import com.mathboard.nativeapp.model.isGeometry
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.LocalFormulaOcrEngine
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import com.mathboard.nativeapp.network.VideoCoverResolver
import com.mathboard.nativeapp.storage.NativePdfEngine
import com.mathboard.nativeapp.storage.NotebookRepository
import com.mathboard.nativeapp.ui.DynamicGeometryDialog
import com.mathboard.nativeapp.ui.gemini.AiWindowMode
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceActions
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceOverlay
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceState
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
import com.mathboard.nativeapp.ui.gemini.SplitCompareState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * MathBoard Studio v7.0.0 — 100% Unified Android Gemini Jetpack Compose + Material 3 UI
 * + 90Hz Pure Kotlin/Rust arm64-v8a Canvas + 20 KaTeX Publication Fonts + 100% Offline GeoGebra 5.4
 * for Samsung Galaxy Tab S10 FE+ (SM-X620).
 */
class MainActivity : AppCompatActivity(), MathBoardCanvasView.Listener, GeminiWorkspaceActions {

    companion object {
        const val EXTRA_OPEN_GEMINI_OVERLAY = "open_gemini_overlay"
    }

    private lateinit var rootFrame: FrameLayout
    private lateinit var canvasView: MathBoardCanvasView
    private lateinit var repository: NotebookRepository
    private val writes by lazy {
        NotebookWrites(repository) { Toast.makeText(this,"保存失败，已保留内存修改。"+it,Toast.LENGTH_LONG).show() }
    }
    internal fun flushWrites() = writes.flush()
    override suspend fun bookSummaries() = writes.summaries()
    private var selectionJob: kotlinx.coroutines.Job? = null
    override fun selectBook(id:String, paneIndex:Int?) {
        val comparison = uiState.compare
        selectionJob?.cancel()
        selectionJob = lifecycleScope.launch {
            try {
                val opened = listOfNotNull(currentDoc,comparison?.left?.doc,comparison?.right?.doc)
                    .firstOrNull { it.id == id }
                val loaded = opened ?: writes.pending(id) ?: withContext(Dispatchers.IO) { repository.load(id) }
                if (comparison !== uiState.compare) return@launch
                if (opened == null) writes.beginSession(repository,id)
                val doc = opened ?: writes.pending(id) ?: loaded
                if (paneIndex == null) onSelectNotebook(doc) else changePane(paneIndex,0,doc,false)
            } catch (e: java.util.concurrent.CancellationException) { throw e }
            catch (e: Exception) { Toast.makeText(this@MainActivity,"无法打开笔记，请检查文件",Toast.LENGTH_SHORT).show() }
        }
    }
    private lateinit var pdfEngine: NativePdfEngine
    private lateinit var ocrClient: OnlineOcrClient
    private lateinit var localOcrEngine: LocalFormulaOcrEngine
    private lateinit var handwritingEngine: HandwritingToTextEngine
    private lateinit var orcaLanClient: OrcaLanRpcClient
    private lateinit var orcaClient: OrcaAiClient
    private lateinit var lanSyncClient: LanSyncClient
    private lateinit var geoGebraSidebar: GeoGebraSidebarController
    private val videoResolver = VideoCoverResolver()

    private val uiState = GeminiWorkspaceState()
    private lateinit var currentDoc: NotebookDoc
    private var pendingExportGgbBase64: String? = null

    private val micPermissionLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Toast.makeText(this, if (granted) "麦克风已授权，实时波形已启用" else "未授予麦克风权限，当前显示波形预览", Toast.LENGTH_SHORT).show()
    }
    private var pendingArtDoc: String? = null
    private var pendingCover = false
    private val importArtwork = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val id = pendingArtDoc
        pendingArtDoc = null
        val cover = pendingCover
        if (uri != null && id == currentDoc.id) lifecycleScope.launch {
            uiState.importingArt = true
            try {
                val key = withContext(Dispatchers.IO) { repository.artwork.importFile(uri) }
                if (currentDoc.id != id) return@launch
                val d = currentDoc.design
                val imports = (d.imports + key).distinct()
                onDesignChange(if (cover) d.copy(cover = key, imports = imports)
                    else d.copy(template = key, useTemplate = true, imports = imports))
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity, "导入失败，${e.message ?: "请使用图片或单页 PDF"}", Toast.LENGTH_LONG).show()
            } finally { uiState.importingArt = false }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString("artDoc", pendingArtDoc)
        outState.putBoolean("coverImport", pendingCover)
        super.onSaveInstanceState(outState)
    }

    override fun onImportArtwork(cover: Boolean) {
        pendingArtDoc = currentDoc.id
        pendingCover = cover
        importArtwork.launch(arrayOf("image/*", "application/pdf"))
    }

    override fun onDesignChange(design: NotebookDesign) {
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

    private val importPdfLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importPdfFromUri(uri) }
    private val exportPdfLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if (uri != null) exportPdfToUri(uri) }
    private val exportPngLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri -> if (uri != null) exportCurrentPagePng(uri) }
    private val importImageLauncher = registerForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) importImagesFromUris(uris)
    }
    private val pickLocalVideoLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) importLocalVideoFromUri(uri)
    }
    private val replaceVideoCoverLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val vid = canvasView.getSelectedVideoCard()
        if (uri != null && vid != null) replaceVideoCoverFromUri(vid.id, uri)
    }
    private val exportMathNoteLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) exportMathNoteToUri(uri) }
    private val importMathNoteLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importMathNoteFromUri(uri) }
    private val importGgbLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importGgbFromUri(uri) }
    private val exportGgbLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.geogebra.file")) { uri ->
        val b64 = pendingExportGgbBase64
        pendingExportGgbBase64 = null
        if (uri != null && !b64.isNullOrBlank()) exportGgbToUri(uri, b64)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        lockHighRefreshRate()
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        @Suppress("DEPRECATION")
        window.statusBarColor = AndroidColor.TRANSPARENT
        @Suppress("DEPRECATION")
        window.navigationBarColor = AndroidColor.TRANSPARENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }
        NativeMathRenderer.initFonts(this)

        repository = NotebookRepository(this)
        pdfEngine = NativePdfEngine(this, repository)
        ocrClient = OnlineOcrClient(this)
        localOcrEngine = LocalFormulaOcrEngine(this)
        handwritingEngine = HandwritingToTextEngine(this)
        orcaLanClient = OrcaLanRpcClient(this)
        orcaClient = OrcaAiClient(ocrClient, orcaLanClient)
        lanSyncClient = LanSyncClient(this)
        pendingArtDoc = savedInstanceState?.getString("artDoc")
        pendingCover = savedInstanceState?.getBoolean("coverImport") ?: false
        val books = repository.summaries()
        currentDoc = books.sortedByDescending { it.id == pendingArtDoc }.firstNotNullOfOrNull { book ->
            runCatching { repository.load(book.id) }.getOrNull()
        }
            ?: repository.listNotebooks().first()
        if (pendingArtDoc != null) uiState.activeSheet = WorkspaceSheet.NOTEBOOK

        rootFrame = FrameLayout(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // 1. 90Hz Pure Native Kotlin + Rust Handwriting Canvas
        canvasView = MathBoardCanvasView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            listener = this@MainActivity
        }
        rootFrame.addView(canvasView)
        uiState.desk.activity = this
        uiState.desk.resize = { fraction ->
            splitRow?.let { row ->
                for (i in 0..1) {
                    val child = row.getChildAt(i)
                    val params = child.layoutParams as android.widget.LinearLayout.LayoutParams
                    params.weight = if (i == 0) fraction else 1f-fraction
                    child.layoutParams = params
                }
            }
        }
        uiState.desk.board = canvasView
        uiState.desk.recognize = { recognizeBitmap(it, uiState.useLocalFormulaOcr) }

        // 2. 100% Offline Bundled GeoGebra 5.4 Controller (hosted inside Gemini-style GeoGebraWindowHost!)
        geoGebraSidebar = GeoGebraSidebarController(
            context = this,
            onInsertPngToCanvas = { b64 ->
                canvasView.addImageCard(b64, 520f, 360f)
                writes.request(currentDoc)
            },
            onRequestImportGgb = { importGgbLauncher.launch(arrayOf("application/vnd.geogebra.file", "application/zip", "*/*")) },
            onRequestExportGgb = { b64 ->
                pendingExportGgbBase64 = b64
                exportGgbLauncher.launch("${currentDoc.title}-GeoGebra.ggb")
            },
            onOpenOfflineGeoFallback = { onOpenDynamicGeo() },
            onRequestOpenWindow = {
                uiState.geoGebraOpen = true
                if (uiState.geoGebraWindowMode == AiWindowMode.MINIMIZED) {
                    uiState.geoGebraWindowMode = AiWindowMode.FLOATING
                }
            },
            onModeChanged = { mode -> uiState.geoGebraMode = mode }
        )

        geoGebraSidebar.cardRequest = ::saveGeoCard
        geoGebraSidebar.onPreview = { card, png ->
            lifecycleScope.launch {
                val preview = withContext(Dispatchers.IO) {
                    runCatching { repository.ggbStore.compressPreview(Base64.decode(png, Base64.DEFAULT)) }.getOrNull()
                }
                if (!preview.isNullOrBlank() && geoGebraSidebar.editing.value === card &&
                    !canvasView.readOnlyReferenceMode && card.previewBase64.isBlank() &&
                    canvasView.referenceTarget().geogebras.any { it === card }) {
                    card.previewBase64 = preview
                    canvasView.invalidate()
                    onDocumentMutated()
                }
            }
        }
        loadQuickColors()
        val prefs = getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE)
        val mode = prefs.getString("lasso_mode", null)
        uiState.lassoMode = LassoMode.entries.firstOrNull { it.name == mode } ?: LassoMode.FREE
        canvasView.lassoMode = uiState.lassoMode
        restoreToolPreferences()
        uiState.stylusOnly = prefs.getBoolean("stylus_only", true)
        canvasView.palmRejection.stylusOnlyWriting = uiState.stylusOnly
        uiState.hideStatusBar = prefs.getBoolean("hide_status_bar", false)
        uiState.useLocalFormulaOcr = prefs.getBoolean("use_local_formula_ocr", false)
        applySystemBarsVisibility(uiState.hideStatusBar)
        lifecycleScope.launch {
            uiState.handwritingModelDownloaded = handwritingEngine.isModelDownloaded()
        }

        // 3. 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome, GeoGebra & Video Popups
        val composeChrome = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                GeminiWorkspaceOverlay(
                    state = uiState,
                    orcaClient = orcaClient,
                    orcaLanClient = orcaLanClient,
                    ocrClient = ocrClient,
                    localOcrEngine = localOcrEngine,
                    lanSyncClient = lanSyncClient,
                    geoGebraController = geoGebraSidebar,
                    actions = this@MainActivity
                )
            }
        }
        rootFrame.addView(composeChrome)

        setContentView(rootFrame)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            insets
        }

        loadActivePageIntoCanvas(resetView = true)
        handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (uiState.compare != null && (canvasView.readOnlyReferenceMode || keyCode == KeyEvent.KEYCODE_F11)) return super.onKeyDown(keyCode,event)
        if (event.isCtrlPressed) {
            when (keyCode) {
                KeyEvent.KEYCODE_Z -> { if (event.isShiftPressed) onRedo() else onUndo(); return true }
                KeyEvent.KEYCODE_Y -> { onRedo(); return true }
                KeyEvent.KEYCODE_V -> { onSmartClipboardPaste(); return true }
                KeyEvent.KEYCODE_D -> { if (canvasView.hasSelection()) { onDuplicateSelection(); return true } }
            }
        }
        if (keyCode == KeyEvent.KEYCODE_F11) {
            onToggleFocusMode()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    private fun syncUiStateFromDoc() {
        val page = currentDoc.currentPage()
        uiState.design = currentDoc.design
        uiState.docTitle = currentDoc.title
        uiState.docSubject = currentDoc.subject
        uiState.pageIndex = currentDoc.activePageIndex
        uiState.pageCount = currentDoc.pages.size
        uiState.isBookmarked = page.bookmarked
        uiState.canvasMode = currentDoc.mode
        uiState.pageHasArt = page.artwork != null
        uiState.pageIsPdf = page.pdfFileName != null
        uiState.paperStyle = page.paperStyle
        uiState.paperTheme = currentDoc.paperTheme
        uiState.geoGebraMode = geoGebraSidebar.currentMode
        geoGebraSidebar.darkTheme = currentDoc.paperTheme.isDark

        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = !currentDoc.paperTheme.isDark
            isAppearanceLightNavigationBars = !currentDoc.paperTheme.isDark
        }
    }

    private var splitRow: android.widget.LinearLayout? = null
    private val jobs = mutableMapOf<MathBoardCanvasView,kotlinx.coroutines.Job>()

    override fun toggleCompare() {
        val row = splitRow
        if (row != null) {
            if (uiState.desk.live) focusPane(1)
            uiState.desk.route(canvasView)
            uiState.insertOpen = false
            jobs.values.forEach { it.cancel() }
            jobs.clear()
            row.removeAllViews()
            rootFrame.removeView(row)
            splitRow = null
            uiState.compare = null
            canvasView.panePage = null
            canvasView.readOnlyReferenceMode = false
            canvasView.setOnTouchListener(null)
            pruneUnusedGgb()
            rootFrame.addView(canvasView,0,FrameLayout.LayoutParams(-1,-1))
            applyTool()
            loadActivePageIntoCanvas(true)
            return
        }
        if (currentDoc.mode != CanvasMode.A4_PAGED) {
            Toast.makeText(this,"请切换到 A4 笔记后对照",Toast.LENGTH_SHORT).show()
            return
        }
        uiState.desk.retract()
        canvasView.reserveReference(0f)
        if (uiState.desk.live && uiState.desk.feed != com.mathboard.nativeapp.feature.presentation.Feed.BOARD) {
            uiState.desk.black = true
            uiState.desk.feed = com.mathboard.nativeapp.feature.presentation.Feed.BOARD
            uiState.desk.refresh()
        }
        uiState.insertOpen = false
        uiState.activeSheet = null
        backgroundJob?.cancel()
        val state = SplitCompareState(currentDoc,currentDoc,(currentDoc.activePageIndex-1).coerceAtLeast(0))
        uiState.compare = state
        val container = android.widget.LinearLayout(this)
        splitRow = container
        rootFrame.removeView(canvasView)
        rootFrame.addView(container,0,FrameLayout.LayoutParams(-1,-1))
        listOf(MathBoardCanvasView(this),canvasView).forEachIndexed { i, board ->
            container.addView(board, android.widget.LinearLayout.LayoutParams(0,-1,1f))
            board.setOnTouchListener { v, event ->
                if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) focusPane(container.indexOfChild(v))
                false
            }
            bindPane(i)
        }
        uiState.desk.resize(uiState.desk.fraction)
        focusPane(1)
    }

    private fun paneBoard(i:Int) = splitRow!!.getChildAt(i) as MathBoardCanvasView
    private fun pane(i:Int) = uiState.compare!!.let { if(i==0) it.left else it.right }
    private fun side(i:Int) = SplitCompareState.Side.entries[i]

    private fun bindPane(i:Int) {
        val p = pane(i)
        val board = paneBoard(i)
        val page = p.doc.pages[p.pageIndex]
        board.listener = null
        board.panePage = page
        board.readOnlyReferenceMode = p.readOnly
        board.bindDocument(p.doc)
        jobs.remove(board)?.cancel()
        if (page.pdfFileName != null || page.artwork != null) jobs[board] = lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { pdfEngine.background(page,1600,2260) }
            if (board.panePage === page) board.updatePdfBackground(bmp)
        }
    }

    private fun focusPane(i:Int) {
        val state = uiState.compare ?: return
        state.activate(side(i))
        if (canvasView !== paneBoard(i)) {
            uiState.insertOpen = false
            uiState.activeSheet = null
            uiState.activeToolSettingsTarget = null
        }
        paneBoard(1-i).listener = null
        canvasView = paneBoard(i)
        canvasView.listener = this
        currentDoc = pane(i).doc
        currentDoc.activePageIndex = pane(i).pageIndex
        uiState.desk.route(paneBoard(1))
        syncUiStateFromDoc()
        applyTool()
        canvasView.lassoMode = uiState.lassoMode
        canvasView.palmRejection.stylusOnlyWriting = uiState.stylusOnly
        if (pane(i).readOnly) canvasView.activeTool = ToolType.LASSO
        canvasView.syncFocus()
        uiState.compareTick++
    }

    override fun changePane(i:Int, delta:Int, book:NotebookDoc?, lock:Boolean) {
        val state = uiState.compare ?: return
        val p = pane(i)
        if (lock) {
            p.readOnly = !p.readOnly
            paneBoard(i).readOnlyReferenceMode = p.readOnly
        }
        if (book != null || delta != 0) {
            if (book != null) state.setDocument(side(i),book)
            else state.setPage(side(i),p.pageIndex+delta)
            bindPane(i)
        }
        focusPane(i)
    }

    override fun swapPanes() {
        val row = splitRow ?: return
        if (uiState.desk.live && !uiState.desk.black) {
            uiState.desk.black = true
            uiState.desk.refresh()
            Toast.makeText(this,"交换时已黑屏，请确认右栏后亮屏",Toast.LENGTH_SHORT).show()
        }
        val first = row.getChildAt(0)
        row.removeView(first)
        row.addView(first)
        uiState.compare!!.swap()
        focusPane(uiState.compare!!.active.ordinal)
    }

    override fun copyAcross(whole:Boolean) {
        val i = 1 - (uiState.compare?.active?.ordinal ?: return)
        val source = canvasView
        val target = paneBoard(i)
        if (target.readOnlyReferenceMode) {
            Toast.makeText(this,"请先解锁目标栏",Toast.LENGTH_SHORT).show()
            return
        }
        if (source.referenceTarget() === target.referenceTarget()) {
            Toast.makeText(this,"请先在另一栏选择不同页面",Toast.LENGTH_SHORT).show()
            return
        }
        val copy = if (whole) source.exportPagePayload() else source.exportSelectionPayload() ?: return
        focusPane(i)
        onSelectTool(ToolType.POINTER)
        target.importSelectionPayload(copy,whole)
    }

    private var backgroundJob: kotlinx.coroutines.Job? = null

    private fun loadActivePageIntoCanvas(resetView: Boolean) {
        canvasView.bindDocument(currentDoc, null, resetView)
        syncUiStateFromDoc()
        loadBackground()
    }

    private fun loadBackground() {
        backgroundJob?.cancel()
        val page = currentDoc.currentPage()
        canvasView.updatePdfBackground(null)
        if (page.pdfFileName == null && page.artwork == null) return
        backgroundJob = lifecycleScope.launch {
            val bmp = withContext(Dispatchers.IO) { pdfEngine.background(page, 1600, 2260) }
            if (currentDoc.currentPage() === page) canvasView.updatePdfBackground(bmp)
        }
    }

    // =========================================================================
    // GeminiWorkspaceActions implementation
    // =========================================================================

    private val toolPrefs by lazy { getSharedPreferences("canvas_tools", Context.MODE_PRIVATE) }

    private fun restoreToolPreferences() = with(uiState) {
        val p = toolPrefs
        penNibStyle = PenNibStyle.entries.firstOrNull { it.name == p.getString("nib", null) } ?: penNibStyle
        penPressureSensitivity = p.getFloat("pressure", penPressureSensitivity)
        pencilGrade = PencilGrade.entries.firstOrNull { it.name == p.getString("grade", null) } ?: pencilGrade
        pencilTiltShading = p.getBoolean("tilt", pencilTiltShading)
        highlighterStraight = p.getBoolean("straight", false)
        highlighterWidth = p.getFloat("markerWidth", highlighterWidth)
        highlighterAlpha = p.getInt("markerAlpha", highlighterAlpha)
        eraserMode = EraserMode.entries.firstOrNull { it.name == p.getString("eraser", null) } ?: eraserMode
        eraserRadius = p.getFloat("radius", eraserRadius)
        eraserHighlighterOnly = p.getBoolean("markerOnly", false)
        laserMode = LaserMode.entries.firstOrNull { it.name == p.getString("laser", null) } ?: laserMode
        laserColor = p.getInt("laserColor", laserColor)
        laserRadius = p.getFloat("laserRadius", laserRadius)
        laserDurationMs = p.getInt("duration", laserDurationMs)
        autoStraighten = p.getBoolean("autoStraighten", true)
        lastShape = ToolType.entries.firstOrNull { it.name == p.getString("shape", null) && it.isGeometry } ?: ToolType.ARROW
        shapeDashed = p.getBoolean("dash", false)
        shapeFilled = p.getBoolean("fill", false)
        doubleArrow = p.getBoolean("doubleArrow", false)
        onSelectTool(ToolType.PEN)
    }

    private val ToolType.inkSlot get() = when {
        isGeometry -> "geometry"
        this == ToolType.PENCIL -> "pencil"
        this == ToolType.HIGHLIGHTER -> "marker"
        else -> "pen"
    }

    private fun applyTool() = with(uiState) {
        canvasView.activeTool = activeTool
        canvasView.activeColor = activeColor
        canvasView.activeWidth = activeWidth
        canvasView.penNibStyle = penNibStyle
        canvasView.penPressureSensitivity = penPressureSensitivity
        canvasView.pencilGrade = pencilGrade
        canvasView.pencilTiltShading = pencilTiltShading
        canvasView.highlighterWidth = highlighterWidth
        canvasView.highlighterAlpha = highlighterAlpha
        canvasView.highlighterStraight = highlighterStraight
        canvasView.eraserMode = eraserMode
        canvasView.eraserRadius = eraserRadius
        canvasView.eraserHighlighterOnly = eraserHighlighterOnly
        canvasView.laserMode = laserMode
        canvasView.laserColor = laserColor
        canvasView.laserRadius = laserRadius
        canvasView.laserDurationMs = laserDurationMs
        canvasView.autoStraightenLine = autoStraighten
        canvasView.shapeDashed = shapeDashed
        canvasView.shapeFilled = shapeFilled
        canvasView.doubleArrow = doubleArrow
        canvasView.invalidate()
    }

    private inline fun updateTool(change: GeminiWorkspaceState.() -> Unit) = with(uiState) {
        change()
        applyTool()
        toolPrefs.edit()
            .putInt(activeTool.inkSlot + "_color", activeColor)
            .putFloat(activeTool.inkSlot + "_width", activeWidth)
            .putString("nib", penNibStyle.name).putFloat("pressure", penPressureSensitivity)
            .putString("grade", pencilGrade.name).putBoolean("tilt", pencilTiltShading)
            .putBoolean("straight", highlighterStraight).putFloat("markerWidth", highlighterWidth)
            .putInt("markerAlpha", highlighterAlpha).putString("eraser", eraserMode.name)
            .putFloat("radius", eraserRadius).putBoolean("markerOnly", eraserHighlighterOnly)
            .putString("laser", laserMode.name).putInt("laserColor", laserColor)
            .putFloat("laserRadius", laserRadius).putInt("duration", laserDurationMs)
            .putBoolean("autoStraighten", autoStraighten)
            .putBoolean("dash", shapeDashed).putBoolean("fill", shapeFilled)
            .putBoolean("doubleArrow", doubleArrow).apply()
    }

    override fun onSelectTool(tool: ToolType) = with(uiState) {
        activeTool = tool
        if (tool.isGeometry && lastShape != tool) {
            lastShape = tool
            toolPrefs.edit().putString("shape", tool.name).apply()
        }
        val defaultColor = if (tool == ToolType.HIGHLIGHTER) 0xFFFFD600.toInt() else 0xFF1C1C1E.toInt()
        activeColor = toolPrefs.getInt(tool.inkSlot + "_color", defaultColor)
        activeWidth = toolPrefs.getFloat(tool.inkSlot + "_width", 3.2f)
        applyTool()
    }

    override fun onStart() {
        super.onStart()
        uiState.desk.start()
    }

    override fun onStop() {
        if (!flushWrites()) android.util.Log.w("NotebookWrites", "Save still pending after 3 seconds")
        uiState.desk.stop()
        super.onStop()
    }

    override fun onDestroy() {
        writes.close()
        uiState.desk.stop()
        super.onDestroy()
    }

    override fun onCanvasContact() {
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

    override fun onSelectColor(color: Int) = updateTool { activeColor = color }

    override fun onLassoMode(mode: LassoMode) {
        uiState.lassoMode = mode
        canvasView.lassoMode = mode
        canvasView.clearSelection()
        getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE).edit().putString("lasso_mode", mode.name).apply()
    }

    override fun onChangeWidth(width: Float) = updateTool { activeWidth = width }
    override fun onChangePenNibStyle(style: PenNibStyle) = updateTool { penNibStyle = style }
    override fun onChangePenPressure(sensitivity: Float) = updateTool { penPressureSensitivity = sensitivity }
    override fun onChangePencilGrade(grade: PencilGrade) = updateTool { pencilGrade = grade }
    override fun onTogglePencilTilt(enabled: Boolean) = updateTool { pencilTiltShading = enabled }
    override fun onChangeHighlighterWidth(width: Float) = updateTool { highlighterWidth = width }
    override fun onChangeHighlighterAlpha(alpha: Int) = updateTool { highlighterAlpha = alpha }
    override fun onStraightHighlighter(enabled: Boolean) = updateTool { highlighterStraight = enabled }
    override fun onChangeEraserMode(mode: EraserMode) = updateTool { eraserMode = mode }
    override fun onChangeEraserRadius(radius: Float) = updateTool { eraserRadius = radius }
    override fun onToggleEraserHighlighterOnly(enabled: Boolean) = updateTool { eraserHighlighterOnly = enabled }
    override fun onChangeLaserMode(mode: LaserMode) = updateTool { laserMode = mode }
    override fun onChangeLaserColor(color: Int) = updateTool { laserColor = color }
    override fun onChangeLaserRadius(radius: Float) = updateTool { laserRadius = radius }
    override fun onChangeLaserDuration(durationMs: Int) = updateTool { laserDurationMs = durationMs }
    override fun onToggleAutoStraighten(enabled: Boolean) = updateTool { autoStraighten = enabled }
    override fun onShapeStyle(dashed: Boolean, filled: Boolean, doubleArrow: Boolean) = updateTool {
        shapeDashed = dashed
        shapeFilled = filled
        this.doubleArrow = doubleArrow
    }

    override fun onClearPageHandwriting() {
        if (canvasView.clearPageHandwriting()) {
            Toast.makeText(this, "已清除本页手写，可撤销", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onToggleStylusOnly(enabled: Boolean) {
        uiState.stylusOnly = enabled
        canvasView.palmRejection.stylusOnlyWriting = enabled
        getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("stylus_only", enabled)
            .apply()
        Toast.makeText(
            this,
            if (enabled) "Pencil 模式已开启：S Pen 书写，手指滑动平移画布" else "Pencil 模式已关闭：手指与 S Pen 均可书写",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onSelectCanvasMode(mode: CanvasMode) {
        canvasView.changeMode(mode)
        writes.request(currentDoc)
        canvasView.invalidate()
        syncUiStateFromDoc()
    }

    override fun onSelectPaperStyle(style: PaperStyle) = changeBackground(style, null)

    override fun onApplyTemplate() = changeBackground(currentDoc.design.style, currentDoc.design.template)

    private fun changeBackground(style: PaperStyle, artwork: String?) {
        val page = currentDoc.currentPage()
        if (page.pdfFileName != null || (currentDoc.design.coverPage && currentDoc.activePageIndex == 0)) return
        page.paperStyle = style
        page.artwork = artwork
        loadBackground()
        writes.request(currentDoc)
        canvasView.invalidate()
        syncUiStateFromDoc()
    }

    override fun onSelectPaperTheme(theme: PaperTheme) {
        currentDoc.paperTheme = theme
        writes.request(currentDoc)
        canvasView.invalidate()
        syncUiStateFromDoc()
    }

    override fun onUndo() { canvasView.undo() }
    override fun onRedo() { canvasView.redo() }
    override fun onResetZoom() { canvasView.resetZoom() }

    override fun onToggleBookmark() {
        currentDoc.currentPage().bookmarked = !currentDoc.currentPage().bookmarked
        writes.request(currentDoc)
        syncUiStateFromDoc()
    }

    override fun onNavigatePage(delta: Int) {
        uiState.compare?.let { changePane(it.active.ordinal,delta,null,false); return }
        val next = (currentDoc.activePageIndex + delta).coerceIn(0, currentDoc.pages.lastIndex)
        if (next == currentDoc.activePageIndex) return
        currentDoc.activePageIndex = next
        writes.request(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onJumpToPage(idx: Int) {
        if (idx !in currentDoc.pages.indices) return
        currentDoc.activePageIndex = idx
        writes.request(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onAddPage() {
        currentDoc.insertPage()
        writes.request(currentDoc)
        loadActivePageIntoCanvas(resetView = currentDoc.mode == CanvasMode.A4_PAGED)
    }

    override fun onPagePull(percent: Int) { uiState.pagePull = percent }
    override fun onPullReleased() {
        if (currentDoc.mode == CanvasMode.A4_PAGED && currentDoc.design.pullToAdd &&
            currentDoc.activePageIndex == currentDoc.pages.lastIndex) onAddPage()
    }

    override fun onDeletePage(idx: Int) {
        if (currentDoc.pages.size <= 1 || idx !in currentDoc.pages.indices) return
        if (currentDoc.design.coverPage && (idx == 0 || currentDoc.pages.size <= 2)) return
        currentDoc.pages.removeAt(idx)
        if (currentDoc.activePageIndex > idx) currentDoc.activePageIndex--
        currentDoc.activePageIndex = currentDoc.activePageIndex.coerceIn(0, currentDoc.pages.lastIndex)
        writes.request(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onToggleGeoGebra() {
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

    override fun onOpenDynamicGeo() {
        DynamicGeometryDialog.show(this, uiState.isDarkUi) { b64, w, h ->
            canvasView.addImageCard(b64, w, h)
            writes.request(currentDoc)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) applySystemBarsVisibility(uiState.hideStatusBar)
    }

    private fun applySystemBarsVisibility(hideStatus: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView) ?: return
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        if (hideStatus) {
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    override fun onToggleFocusMode() {
        uiState.focusMode = !uiState.focusMode
    }

    override fun onToggleHideStatusBar(hide: Boolean) {
        uiState.hideStatusBar = hide
        getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("hide_status_bar", hide)
            .apply()
        applySystemBarsVisibility(hide)
    }

    override fun onRunOcr() {
        val targeted = canvasView.hasSelection()
        val useLocal = uiState.useLocalFormulaOcr
        Toast.makeText(
            this,
            if (useLocal) "正在通过本地小模型离线识别公式…"
            else if (targeted) "正在识别选区公式…" else "正在识别当前页手写公式…",
            Toast.LENGTH_SHORT
        ).show()
        recognizeBitmap(canvasView.exportInkOnlyForOcrBitmap(),useLocal)
    }

    private fun recognizeBitmap(bmp:Bitmap,useLocal:Boolean) {
        lifecycleScope.launch {
            try {
                val latex = if (useLocal) {
                    localOcrEngine.recognizeBitmap(bmp)
                } else {
                    ocrClient.recognizeBitmap(bmp)
                }
                uiState.ocrResultIsText = false
                uiState.ocrResultLatex = latex
                uiState.activeSheet = WorkspaceSheet.OCR_RESULT
            } catch (e: Throwable) {
                Toast.makeText(this@MainActivity, e.message ?: "识别失败", Toast.LENGTH_LONG).show()
            } finally {
                bmp.recycle()
            }
        }
    }

    override fun onToggleUseLocalFormulaOcr(useLocal: Boolean) {
        uiState.useLocalFormulaOcr = useLocal
        getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE)
            .edit()
            .putBoolean("use_local_formula_ocr", useLocal)
            .apply()
    }

    override fun onDownloadLocalFormulaModel() {
        lifecycleScope.launch { localOcrEngine.downloadModel() }
    }

    override fun onCancelLocalFormulaModel() {
        localOcrEngine.cancelDownload()
    }

    override fun onDeleteLocalFormulaModel() {
        localOcrEngine.deleteModel()
        if (uiState.useLocalFormulaOcr) onToggleUseLocalFormulaOcr(false)
    }

    override fun onDownloadHandwritingModel() {
        uiState.handwritingModelBusy = true
        lifecycleScope.launch {
            try {
                handwritingEngine.downloadModel()
                uiState.handwritingModelDownloaded = true
                Toast.makeText(this@MainActivity, "离线中文手写识别模型已就绪", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(this@MainActivity, "手写模型下载失败：${e.message}", Toast.LENGTH_LONG).show()
            } finally {
                uiState.handwritingModelBusy = false
            }
        }
    }

    override fun onDeleteHandwritingModel() {
        uiState.handwritingModelBusy = true
        lifecycleScope.launch {
            try {
                handwritingEngine.deleteModel()
                uiState.handwritingModelDownloaded = false
                Toast.makeText(this@MainActivity, "已删除离线手写识别模型", Toast.LENGTH_SHORT).show()
            } finally {
                uiState.handwritingModelBusy = false
            }
        }
    }

    override fun onConvertHandwritingToText() {
        val strokes = canvasView.getSelectedOrRecentStrokes()
        if (strokes.isEmpty()) {
            Toast.makeText(this, "当前没有可转换的手写笔迹", Toast.LENGTH_SHORT).show()
            return
        }
        Toast.makeText(this, "正在离线识别手写文字…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            try {
                val text = handwritingEngine.recognizeStrokes(strokes)
                if (text.isBlank()) {
                    Toast.makeText(this@MainActivity, "未识别到清晰文字，请写工整后重试", Toast.LENGTH_SHORT).show()
                } else {
                    uiState.handwritingModelDownloaded = true
                    uiState.ocrResultIsText = true
                    uiState.ocrResultLatex = text
                    uiState.activeSheet = WorkspaceSheet.OCR_RESULT
                }
            } catch (e: Throwable) {
                Toast.makeText(this@MainActivity, "手写转文字失败：${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onReplaceStrokesWithFormula(latex: String, bgColor: Int) {
        canvasView.replaceSelectedStrokesWithFormula(latex, bgColor)
        writes.request(currentDoc)
        Toast.makeText(this, "已替换原手写为公式卡片", Toast.LENGTH_SHORT).show()
    }

    override fun onReplaceStrokesWithText(text: String) {
        canvasView.replaceSelectedStrokesWithText(text)
        writes.request(currentDoc)
        Toast.makeText(this, "已替换原手写为文本", Toast.LENGTH_SHORT).show()
    }

    override fun onInsertTextNearStrokes(text: String) {
        canvasView.insertTextNearStrokes(text)
        writes.request(currentDoc)
        Toast.makeText(this, "已插入识别文本", Toast.LENGTH_SHORT).show()
    }

    override fun onScaleSelection(factor: Float) {
        canvasView.scaleSelection(factor)
    }

    override fun onDuplicateSelection() {
        canvasView.duplicateSelection()
        Toast.makeText(this, "已复制选中对象", Toast.LENGTH_SHORT).show()
    }

    override fun onDeleteSelection() {
        canvasView.deleteSelection()
    }

    override fun onEditSelectedCard() {
        canvasView.getSelectedFormulaCard()?.let { onFormulaDoubleTapped(it); return }
        canvasView.getSelectedTextCard()?.let { onTextDoubleTapped(it); return }
    }

    override fun onPlaySelectedVideo() {
        val vid = canvasView.getSelectedVideoCard() ?: return
        onVideoCardTapped(vid)
    }

    override fun onReplaceSelectedVideoCover() {
        if (canvasView.getSelectedVideoCard() == null) return
        replaceVideoCoverLauncher.launch(arrayOf("image/*"))
    }

    override fun onSendSelectionToGeoGebra() {
        val latex = canvasView.getSelectedFormulaLatex()
        if (!latex.isNullOrBlank()) {
            geoGebraSidebar.sendLatexToGeoGebra(latex)
        } else {
            Toast.makeText(this, "请先选中一个 LaTeX 公式卡片再发送到 GeoGebra", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInsertFormulaBlocks(rawLatex: String, bgColor: Int) {
        val blocks = splitMultiBlockLatex(rawLatex)
        var insertedFormulas = 0
        var textY = 120f
        blocks.forEach { (isMath, content) ->
            if (isMath) {
                canvasView.addFormulaCard(content, bgColor)
                insertedFormulas++
            } else {
                canvasView.addTextCard(90f, textY, content)
                textY += 72f
            }
        }
        writes.request(currentDoc)
        if (blocks.size > 1) Toast.makeText(this, "已自动识别并插入 $insertedFormulas 个公式与 ${blocks.size - insertedFormulas} 段文字", Toast.LENGTH_SHORT).show()
    }

    override fun onUpdateFormulaCard(id: String, newLatex: String, bgColor: Int) {
        canvasView.updateFormulaLatex(id, newLatex, bgColor)
        Toast.makeText(this, "公式已更新", Toast.LENGTH_SHORT).show()
    }

    override fun onSendLatexToGeoGebra(latex: String) {
        geoGebraSidebar.sendLatexToGeoGebra(latex)
    }

    override fun onSaveGraph(card: GraphCard) {
        canvasView.saveGraph(card)
    }

    override fun onEditGraph() {
        uiState.graphToEdit = canvasView.selectedGraph() ?: return
        uiState.activeSheet = WorkspaceSheet.RUST_CALC
    }

    override fun onInsertTextAt(worldX: Float, worldY: Float, text: String) {
        canvasView.addTextCard(worldX, worldY, text)
        writes.request(currentDoc)
    }

    override fun onInsertTextCenter(text: String) {
        canvasView.addTextCard(100f, 150f, text)
        writes.request(currentDoc)
    }

    override fun onUpdateTextCard(id: String, newText: String) {
        canvasView.updateTextContent(id, newText)
        Toast.makeText(this, "文本已更新", Toast.LENGTH_SHORT).show()
    }

    override fun onPickGalleryImage() {
        importImageLauncher.launch(arrayOf("image/*"))
    }

    override fun onPickLocalVideo() {
        pickLocalVideoLauncher.launch(arrayOf("video/*"))
    }

    override fun onSmartClipboardPaste() {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val clip = cm.primaryClip
        if (clip == null || clip.itemCount == 0) {
            Toast.makeText(this, "剪贴板为空", Toast.LENGTH_SHORT).show()
            return
        }
        val item = clip.getItemAt(0)
        val uri = item.uri
        if (uri != null && contentResolver.getType(uri)?.startsWith("image/") == true) {
            importImagesFromUris(listOf(uri))
            return
        }
        val text = item.coerceToText(this)?.toString()?.trim().orEmpty()
        if (text.isBlank()) {
            Toast.makeText(this, "剪贴板没有可粘贴内容", Toast.LENGTH_SHORT).show()
            return
        }
        if (VideoCoverResolver.looksLikeVideoInput(text)) {
            onInsertVideoUrl(text, "00:00")
            return
        }
        if (looksLikeLatex(text)) {
            onInsertFormulaBlocks(text)
            return
        }
        onInsertTextCenter(text)
        Toast.makeText(this, "已从剪贴板粘贴文本", Toast.LENGTH_SHORT).show()
    }

    override fun onInsertVideoUrl(url: String, timestamp: String) {
        Toast.makeText(this, "正在解析视频信息与封面…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            try {
                val card = videoResolver.resolveToCard(url, timestamp)
                canvasView.addVideoCard(card)
                writes.request(currentDoc)
                Toast.makeText(this@MainActivity, "已插入视频卡片，轻点卡片即可应用内播放", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(this@MainActivity, e.message ?: "视频解析失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onInsertVideoSnapshot(bmp: Bitmap) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val baos = ByteArrayOutputStream()
                bmp.compress(Bitmap.CompressFormat.JPEG, 90, baos)
                val aspect = bmp.width.toFloat() / max(1, bmp.height).toFloat()
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                withContext(Dispatchers.Main) {
                    canvasView.addImageCard(b64, 480f, (480f / aspect).coerceIn(180f, 600f))
                    writes.request(currentDoc)
                    Toast.makeText(this@MainActivity, "已将视频画面截屏插入画布", Toast.LENGTH_SHORT).show()
                }
            } finally {
                bmp.recycle()
            }
        }
    }

    override fun onOpenExternalUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { Toast.makeText(this, "无法打开链接：$url", Toast.LENGTH_SHORT).show() }
    }

    override fun onImportPdf() { if (splitRow != null) toggleCompare(); importPdfLauncher.launch(arrayOf("application/pdf")) }
    override fun onExportPdf() { exportPdfLauncher.launch("${currentDoc.title}.pdf") }
    override fun onExportPng() { exportPngLauncher.launch("${currentDoc.title}-P${currentDoc.activePageIndex + 1}.png") }
    override fun onExportMathNote() { exportMathNoteLauncher.launch("${currentDoc.title}.mathnote") }
    override fun onImportMathNote() { importMathNoteLauncher.launch(arrayOf("application/json", "*/*")) }

    override fun onCurrentNotebook(): NotebookDoc = currentDoc

    override fun onSelectNotebook(doc: NotebookDoc) {
        currentDoc = doc
        loadActivePageIntoCanvas(resetView = true)
    }

    override fun onCreateNotebook(count: Int) {
        val fresh = NotebookDoc(title = "数学笔记 ${count + 1}")
        writes.request(fresh)
        currentDoc = fresh
        loadActivePageIntoCanvas(resetView = true)
    }

    override suspend fun onDuplicateNotebook(docId: String) {
        runCatching {
            val src = writes.pending(docId) ?: withContext(Dispatchers.IO) { repository.load(docId) }
            val cloned = src.copy(id = java.util.UUID.randomUUID().toString(), title = "${src.title} 副本")
            writes.request(cloned.snapshot())
            Toast.makeText(this, "已复制笔记本：${cloned.title}", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, "复制失败：${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pruneUnusedGgb() {
        val protected = currentDoc.pages.flatMap { it.geogebras }.map { it.ggbFileName }.toSet() +
            canvasView.historyGgbKeys()
        lifecycleScope.launch(Dispatchers.IO) {
            runCatching { repository.pruneGgb(protected) }.onFailure {
                android.util.Log.w("MathBoard","Skipped GGB cleanup",it)
            }
        }
    }

    override fun onDeleteNotebook(docId: String) {
        writes.delete(docId)
        pruneUnusedGgb()
    }

    override fun onRenameNotebook(title: String, subject: String) {
        if (title.isNotEmpty()) currentDoc.title = title
        if (subject.isNotEmpty()) currentDoc.subject = subject
        writes.request(currentDoc)
        syncUiStateFromDoc()
    }

    override fun onAddQuickColor(color: Int) {
        if (!uiState.quickColors.contains(color) && uiState.quickColors.size < 10) {
            uiState.quickColors.add(color)
            saveQuickColors()
        }
    }

    override fun onRemoveQuickColor(color: Int) {
        if (uiState.quickColors.size > 1) {
            uiState.quickColors.remove(color)
            saveQuickColors()
        }
    }

    private fun loadQuickColors() {
        val saved = getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE).getString("quick_colors", null)
        if (!saved.isNullOrBlank()) {
            val parsed = saved.split(",").mapNotNull { it.toIntOrNull() }
            if (parsed.isNotEmpty()) {
                uiState.quickColors.clear()
                uiState.quickColors.addAll(parsed.take(10))
            }
        }
    }

    private fun saveQuickColors() {
        getSharedPreferences("mathboard_prefs", Context.MODE_PRIVATE)
            .edit()
            .putString("quick_colors", uiState.quickColors.joinToString(","))
            .apply()
    }

    override fun onCaptureCanvasSnapshot(): Bitmap? = runCatching { canvasView.captureForAssistant(false) }.getOrNull()
    override fun onCaptureSelectionSnapshot(): Bitmap? = runCatching { canvasView.captureForAssistant(true) }.getOrNull()

    override fun onRequestMicPermission() {
        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    override suspend fun onSyncPush(url: String): String {
        lanSyncClient.saveServerUrl(url)
        return runCatching {
            lanSyncClient.pushNotebookJson(currentDoc.id, repository.serializeDocToJsonString(currentDoc))
        }.getOrElse { it.message ?: "上传失败" }
    }

    override suspend fun onSyncPull(url: String): String {
        lanSyncClient.saveServerUrl(url)
        return runCatching {
            val target = currentDoc
            val revision = writes.version()
            val payload = lanSyncClient.pullNotebookJson(target.id)
            val pulled = withContext(Dispatchers.IO) {
                val json = org.json.JSONObject(payload)
                val incoming = NotebookJson.fromJson(json)
                require(incoming.id == target.id)
                repository.artwork.restore(json)
                repository.ggbStore.restore(json)
                incoming
            }
            withContext(Dispatchers.Main) {
                check(currentDoc === target && revision == writes.version()) { "本地笔记已变化，已取消覆盖" }
                writes.request(pulled)
                currentDoc = pulled
                loadActivePageIntoCanvas(resetView = false)
            }
            "已拉取最新笔记"
        }.getOrElse { it.message ?: "拉取失败" }
    }

    // =========================================================================
    // SAF File Interop & Helpers
    // =========================================================================

    private fun looksLikeLatex(raw: String): Boolean {
        return raw.contains("\\[") || raw.contains("$$") || raw.contains("\\frac") ||
            raw.contains("\\sqrt") || raw.contains("\\boxed") || raw.contains("\\int") ||
            raw.contains("\\sum") || raw.contains("\\pm")
    }

    /**
     * Splits mixed Chinese derivation text + \[...\] / $$...$$ multi-block LaTeX into ordered (isMath, content) pairs.
     */
    private fun splitMultiBlockLatex(raw: String): List<Pair<Boolean, String>> {
        val blockRegex = Regex("""\\\[([\s\S]+?)\\\]|\$\$([\s\S]+?)\$\$""")
        val matches = blockRegex.findAll(raw).toList()
        if (matches.isNotEmpty()) {
            val out = mutableListOf<Pair<Boolean, String>>()
            var cursor = 0
            for (m in matches) {
                val before = raw.substring(cursor, m.range.first).trim()
                if (before.isNotEmpty()) out.add(false to before)
                val expr = (m.groupValues[1].ifEmpty { m.groupValues[2] }).trim()
                if (expr.isNotEmpty()) out.add(true to expr)
                cursor = m.range.last + 1
            }
            val tail = raw.substring(cursor).trim()
            if (tail.isNotEmpty()) out.add(false to tail)
            if (out.isNotEmpty()) return out
        }
        val paragraphs = raw.split(Regex("\\n\\s*\\n")).map { it.trim().trim('$') }.filter { it.isNotEmpty() }
        return if (paragraphs.size > 1) paragraphs.map { true to it } else listOf(true to raw.trim().trim('$'))
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_ASSIST || intent?.getBooleanExtra(EXTRA_OPEN_GEMINI_OVERLAY, false) == true) {
            uiState.aiInitialIncludeCanvas = false
            uiState.showGeminiAi = true
            return
        }
        val uri = intent?.data ?: return
        if (uiState.compare != null) toggleCompare()
        if (intent.action == Intent.ACTION_VIEW) {
            val mime = intent.type ?: runCatching { contentResolver.getType(uri) }.getOrNull().orEmpty()
            val str = uri.lastPathSegment.orEmpty()
            when {
                mime.contains("pdf") || str.endsWith(".pdf", ignoreCase = true) -> importPdfFromUri(uri)
                mime == "application/vnd.geogebra.file" || str.endsWith(".ggb", ignoreCase = true) -> importGgbFromUri(uri,true)
                else -> importMathNoteFromUri(uri)
            }
        }
    }

    private val pickGgbCard = registerForActivityResult(ActivityResultContracts.OpenDocument()) {
        if (it != null) importGgbFromUri(it, true)
    }
    override fun onImportGgbCard() = pickGgbCard.launch(arrayOf("*/*"))

    private var openCardJob: kotlinx.coroutines.Job? = null
    override fun onGeoGebraCardTapped(card: GeoGebraCard) {
        val origin = canvasView.referenceTarget()
        openCardJob?.cancel()
        geoGebraSidebar.exitCard()
        openCardJob = lifecycleScope.launch {
            try {
                val bytes = withContext(Dispatchers.IO) { repository.ggbStore.read(card.ggbFileName) }
                if (canvasView.referenceTarget() === origin && origin.geogebras.any { it === card }) {
                    geoGebraSidebar.openCard(card,bytes)
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Toast.makeText(this@MainActivity,e.message,Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveGeoCard(update: Boolean) {
        val board = canvasView
        val page = board.referenceTarget()
        val old = if (update) geoGebraSidebar.editing.value ?: return else null
        if (board.readOnlyReferenceMode || (old != null && page.geogebras.none { it === old })) {
            Toast.makeText(this,"请回到原卡片所在的可编辑页面",Toast.LENGTH_SHORT).show()
            return
        }
        if (geoGebraSidebar.cardResponse != null) return
        geoGebraSidebar.cardResponse = response@{ tag, data ->
            if (update != (tag == "ggb_card_update") || (update && old !== geoGebraSidebar.editing.value)) return@response
            geoGebraSidebar.cardResponse = null
            lifecycleScope.launch {
                try {
                    val (hash,mode,preview) = withContext(Dispatchers.IO) {
                        val o = org.json.JSONObject(data)
                        val bytes = Base64.decode(o.getString("b64"),Base64.DEFAULT)
                        val png = Base64.decode(o.getString("png"),Base64.DEFAULT)
                        Triple(repository.ggbStore.store(bytes),o.getString("mode"),repository.ggbStore.compressPreview(png))
                    }
                    check(board === canvasView && board.referenceTarget() === page && !board.readOnlyReferenceMode &&
                        (old == null || (old === geoGebraSidebar.editing.value && page.geogebras.any { it === old }))) { "页面已变化，请重新保存" }
                    val next = (old ?: GeoGebraCard(x=0f,y=0f,title="GeoGebra.ggb",ggbFileName=hash))
                        .copy(ggbFileName=hash,appMode=mode,previewBase64=preview)
                    board.putGgb(next,update)
                    if (old === geoGebraSidebar.editing.value) geoGebraSidebar.editing.value = next
                    Toast.makeText(this@MainActivity,"GGB 卡片已保存",Toast.LENGTH_SHORT).show()
                } catch (e:Exception) { Toast.makeText(this@MainActivity,e.message,Toast.LENGTH_LONG).show() }
            }
        }
        val pending = geoGebraSidebar.cardResponse
        lifecycleScope.launch {
            kotlinx.coroutines.delay(20000)
            if (geoGebraSidebar.cardResponse === pending) {
                geoGebraSidebar.cardResponse = null
                Toast.makeText(this@MainActivity,"导出超时，请重新保存",Toast.LENGTH_SHORT).show()
            }
        }
        geoGebraSidebar.exportCard(update)
    }

    private fun importGgbFromUri(uri: Uri, asCard: Boolean = false) {
        val origin = canvasView.referenceTarget()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val (mode,bytes,card) = repository.ggbStore.importFile(contentResolver,uri,asCard)
                if (card != null) {
                    withContext(Dispatchers.Main) {
                        check(canvasView.referenceTarget() === origin && !canvasView.readOnlyReferenceMode) { "请返回原编辑页" }
                        canvasView.putGgb(card)
                    }
                    return@launch
                }
                withContext(Dispatchers.Main) {
                    geoGebraSidebar.loadGgbBytes(bytes, mode)
                    uiState.geoGebraOpen = true
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "导入 .ggb 失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun exportGgbToUri(uri: Uri, base64Ggb: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                contentResolver.openOutputStream(uri)?.use { out -> out.write(Base64.decode(base64Ggb, Base64.DEFAULT)); out.flush() }
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "已导出 .ggb 构造文件", Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "导出 .ggb 失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun importPdfFromUri(uri: Uri) {
        Toast.makeText(this, "正在导入 PDF 讲义…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                var name = "PDF 讲义"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) { val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME); if (idx >= 0) name = c.getString(idx) ?: name }
                }
                val doc = pdfEngine.importPdfIntoNotebook(uri, name)
                repository.save(doc)
                withContext(Dispatchers.Main) {
                    currentDoc = doc; loadActivePageIntoCanvas(resetView = true)
                    Toast.makeText(this@MainActivity, "已导入 ${doc.pages.size} 页 PDF", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "导入失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun exportPdfToUri(uri: Uri) {
        Toast.makeText(this, "正在导出批注 PDF…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                pdfEngine.exportNotebookToPdf(currentDoc, uri)
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "已导出批注 PDF", Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "导出失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun exportCurrentPagePng(uri: Uri) {
        val page = currentDoc.currentPage()
        lifecycleScope.launch {
            backgroundJob?.join()
            if (page !== currentDoc.currentPage()) return@launch
            val bmp = canvasView.exportCurrentPageBitmap()
            try {
                withContext(Dispatchers.IO) {
                    requireNotNull(contentResolver.openOutputStream(uri)).use { out ->
                        check(bmp.compress(Bitmap.CompressFormat.PNG, 96, out))
                    }
                }
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "已导出当前页高清 PNG", Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "PNG 导出失败：${e.message}", Toast.LENGTH_LONG).show() }
            } finally { bmp.recycle() }
        }
    }

    private fun importImagesFromUris(uris: List<Uri>) {
        lifecycleScope.launch(Dispatchers.IO) {
            var count = 0
            for (uri in uris) {
                try {
                    val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: continue
                    val orig = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: continue
                    val maxSide = 1600f
                    val scale = if (max(orig.width, orig.height) > maxSide) maxSide / max(orig.width, orig.height) else 1f
                    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(orig, (orig.width * scale).roundToInt(), (orig.height * scale).roundToInt(), true).also { orig.recycle() } else orig
                    val baos = ByteArrayOutputStream()
                    val fmt = if (scaled.hasAlpha()) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
                    scaled.compress(fmt, 88, baos)
                    val aspect = scaled.width.toFloat() / max(1, scaled.height).toFloat()
                    scaled.recycle()
                    val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    withContext(Dispatchers.Main) {
                        canvasView.addImageCard(b64, 460f, (460f / aspect).coerceIn(180f, 640f))
                        count++
                    }
                } catch (_: Throwable) {
                }
            }
            withContext(Dispatchers.Main) {
                if (count > 0) {
                    writes.request(currentDoc)
                    Toast.makeText(this@MainActivity, "已插入 $count 张高清图片（移动模式可拖动/缩放）", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this@MainActivity, "图片格式不支持或读取失败", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun importLocalVideoFromUri(uri: Uri) {
        Toast.makeText(this, "正在导入本地视频…", Toast.LENGTH_SHORT).show()
        runCatching {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                var displayName = "本地视频"
                contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) displayName = c.getString(idx) ?: displayName
                    }
                }
                var durationLabel = "本地视频"
                var coverB64 = ""
                val mmr = MediaMetadataRetriever()
                try {
                    mmr.setDataSource(this@MainActivity, uri)
                    val durMs = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                    if (durMs > 0L) {
                        durationLabel = "本地视频 · ${VideoCoverResolver.formatSeconds((durMs / 1000L).toInt())}"
                    }
                    val frame = mmr.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        ?: mmr.getFrameAtTime(0L)
                    if (frame != null) {
                        val scale = if (max(frame.width, frame.height) > 720f) 720f / max(frame.width, frame.height) else 1f
                        val thumb = if (scale < 1f) {
                            Bitmap.createScaledBitmap(frame, (frame.width * scale).roundToInt(), (frame.height * scale).roundToInt(), true)
                                .also { frame.recycle() }
                        } else frame
                        val baos = ByteArrayOutputStream()
                        thumb.compress(Bitmap.CompressFormat.JPEG, 82, baos)
                        thumb.recycle()
                        coverB64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                    }
                } finally {
                    runCatching { mmr.release() }
                }
                val card = VideoCard(
                    x = 120f,
                    y = 160f,
                    title = displayName,
                    author = durationLabel,
                    sourceUrl = uri.toString(),
                    timestampNote = "00:00",
                    coverBase64 = coverB64
                )
                withContext(Dispatchers.Main) {
                    canvasView.addVideoCard(card)
                    writes.request(currentDoc)
                    Toast.makeText(this@MainActivity, "已插入本地视频卡片，轻点即可原生播放", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@MainActivity, "本地视频导入失败：${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun replaceVideoCoverFromUri(videoId: String, uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@launch
                val orig = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return@launch
                val scale = if (max(orig.width, orig.height) > 960f) 960f / max(orig.width, orig.height) else 1f
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(orig, (orig.width * scale).roundToInt(), (orig.height * scale).roundToInt(), true).also { orig.recycle() } else orig
                val baos = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 85, baos)
                scaled.recycle()
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                withContext(Dispatchers.Main) {
                    canvasView.updateVideoCover(videoId, b64)
                    Toast.makeText(this@MainActivity, "已更换视频卡片封面", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "更换封面失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun exportMathNoteToUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                repository.exportMathNoteToUri(currentDoc, uri)
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "已导出 .mathnote 完整备份", Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "备份失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun importMathNoteFromUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val imported = repository.importMathNoteFromUri(uri)
                withContext(Dispatchers.Main) {
                    currentDoc = imported; loadActivePageIntoCanvas(resetView = true)
                    Toast.makeText(this@MainActivity, "已恢复：${imported.title}", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "恢复失败：${e.message}", Toast.LENGTH_LONG).show() }
            }
        }
    }

    private fun lockHighRefreshRate() {
        runCatching {
            val d: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
            val best = d?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
            val lp = window.attributes
            lp.preferredDisplayModeId = best.modeId
            lp.preferredRefreshRate = best.refreshRate
            window.attributes = lp
        }
    }

    // =========================================================================
    // MathBoardCanvasView.Listener callbacks
    // =========================================================================

    override fun onDocumentMutated() {
        canvasView.invalidatePageContent()
        uiState.compare?.let {
            val peer = paneBoard(1-it.active.ordinal)
            if (peer.referenceTarget() === canvasView.referenceTarget()) peer.invalidatePeerHistory()
        }
        writes.request(currentDoc)
    }

    override fun onZoomChanged(zoomPercent: Int) {
        uiState.canvasZoom = canvasView.currentZoom
        uiState.zoomPercent = zoomPercent
    }

    override fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean) {
        uiState.canUndo = canUndo
        uiState.canRedo = canRedo
    }

    override fun onSelectionChanged(hasSelection: Boolean) {
        uiState.hasSelection = hasSelection
        uiState.selectedCardType = if (hasSelection) canvasView.getSelectedCardType() else null
    }

    override fun onRequestTextInsert(worldX: Float, worldY: Float) {
        uiState.editingTextId = null
        uiState.editingTextInitial = ""
        uiState.textInsertWorldPoint = Pair(worldX, worldY)
        uiState.activeSheet = WorkspaceSheet.TEXT_INSERT
    }

    override fun onFormulaDoubleTapped(card: FormulaCard) {
        uiState.editingFormulaId = card.id
        uiState.formulaInitialLatex = card.latex
        uiState.formulaBgColor = card.bgColor
        uiState.activeSheet = WorkspaceSheet.FORMULA_EDITOR
    }

    override fun onTextDoubleTapped(card: TextCard) {
        uiState.editingTextId = card.id
        uiState.editingTextInitial = card.text
        uiState.activeSheet = WorkspaceSheet.TEXT_INSERT
    }

    override fun onVideoCardTapped(video: VideoCard) {
        uiState.activeVideoCard = video
        if (uiState.videoWindowMode == AiWindowMode.MINIMIZED) {
            uiState.videoWindowMode = AiWindowMode.FLOATING
        }
    }
}
