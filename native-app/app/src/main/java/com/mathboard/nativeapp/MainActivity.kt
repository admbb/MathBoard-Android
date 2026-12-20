package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.Display
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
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
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.OfflineOcrRouter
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Window, activity results and workspace action routing. */
class MainActivity : AppCompatActivity(), MathBoardCanvasView.Listener, GeminiWorkspaceActions {

    companion object {
        const val EXTRA_OPEN_GEMINI_OVERLAY = "open_gemini_overlay"
    }

    internal lateinit var rootFrame: FrameLayout
    internal lateinit var canvasView: MathBoardCanvasView
    internal lateinit var repository: NotebookRepository
    internal val workspace by viewModels<WorkspaceViewModel>()
    internal val writes by lazy {
        val app = applicationContext
        workspace.writes(repository) { Toast.makeText(app,"保存失败，已保留内存修改。"+it,Toast.LENGTH_LONG).show() }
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
                val doc = opened ?: writes.pending(id) ?: loaded
                if (paneIndex == null) onSelectNotebook(doc) else changePane(paneIndex,0,doc,false)
            } catch (e: java.util.concurrent.CancellationException) { throw e }
            catch (e: Exception) { Toast.makeText(this@MainActivity,"无法打开笔记，请检查文件",Toast.LENGTH_SHORT).show() }
        }
    }
    internal lateinit var pdfEngine: NativePdfEngine
    internal lateinit var ocrClient: OnlineOcrClient
    internal lateinit var localOcrEngine: OfflineOcrRouter
    internal val handwritingEngine by lazy { HandwritingToTextEngine(applicationContext) }
    private lateinit var orcaLanClient: OrcaLanRpcClient
    private lateinit var orcaClient: OrcaAiClient
    internal lateinit var lanSyncClient: LanSyncClient
    internal lateinit var geoGebraSidebar: GeoGebraSidebarController
    internal val videoResolver by lazy { VideoCoverResolver() }

    internal val settings by lazy { SettingsRepository(this) }
    internal val uiState by lazy { GeminiWorkspaceState() }
    private var ready = false
    private var compatibility = false
    private val recovery by lazy { StartupRecovery(this) }
    internal var currentDoc: NotebookDoc
        get() = workspace.currentDoc
        set(value) { uiState.room?.switching(value); workspace.currentDoc = value }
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
        if (ready) workspace.checkpoint()
        outState.putBoolean("compatibility", compatibility)
        outState.putBoolean("recoveryScreen", !ready)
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
    internal val replaceVideoCoverLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
        recovery.watch()
        compatibility = savedInstanceState?.getBoolean("compatibility") == true
        fun recover(detail: String) = showRecovery(detail) { safe ->
            compatibility = safe
            recovery.acknowledge()
            recreate()
        }
        recovery.previous()?.let { recover(it); return }
        try {
            openWorkspace(savedInstanceState)
            ready = true
        } catch (error: Exception) {
            recover(startupTrace(error))
        } catch (error: LinkageError) {
            recover(startupTrace(error))
        }
    }

    private fun openWorkspace(savedInstanceState: Bundle?) {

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
        lifecycleScope.launch(Dispatchers.IO) {
            PreferenceStores.ordinary(applicationContext)
            runCatching { com.mathboard.nativeapp.network.SecureCredentialStore.open(applicationContext) }
        }
        NativeMathRenderer.initFonts(this)

        repository = NotebookRepository(applicationContext)
        pdfEngine = NativePdfEngine(this, repository)
        ocrClient = OnlineOcrClient(this)
        localOcrEngine = OfflineOcrRouter(this)
        orcaLanClient = OrcaLanRpcClient(this)
        orcaClient = OrcaAiClient(ocrClient, orcaLanClient)
        lanSyncClient = LanSyncClient(this)
        pendingArtDoc = savedInstanceState?.getString("artDoc")
        pendingCover = savedInstanceState?.getBoolean("coverImport") ?: false
        if (compatibility && savedInstanceState?.getBoolean("recoveryScreen") == true) {
            workspace.comparison = null
            workspace.editing.value = null
            workspace.currentDoc = NotebookDoc(title = "临时笔记")
            pendingArtDoc = null
        } else workspace.restore(pendingArtDoc, { id -> runCatching { repository.load(id) }.getOrNull() }) {
            runCatching { repository.summaries() }.getOrDefault(emptyList()).firstNotNullOfOrNull { book ->
                runCatching { repository.load(book.id) }.getOrNull()
            } ?: repository.startupFallback { message ->
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            }
        }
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
        uiState.room = com.mathboard.nativeapp.collab.CollabSessionController(this)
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
        uiState.desk.previewNote = ::renderReferenceNote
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
            editing = workspace.editing,
            onModeChanged = { mode -> uiState.geoGebraMode = mode }
        )

        geoGebraSidebar.cardRequest = { dispatch(WorkspaceEvent.Geo(it)) }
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
        val prefs = settings.general
        val mode = prefs.getString("lasso_mode", null)
        uiState.lassoMode = LassoMode.entries.firstOrNull { it.name == mode } ?: LassoMode.FREE
        canvasView.lassoMode = uiState.lassoMode
        restoreToolPreferences()
        uiState.stylusOnly = prefs.getBoolean("stylus_only", true)
        canvasView.palmRejection.stylusOnlyWriting = uiState.stylusOnly
        uiState.hideStatusBar = prefs.getBoolean("hide_status_bar", false)
        uiState.useLocalFormulaOcr = prefs.getBoolean("use_local_formula_ocr", false)
        applySystemBarsVisibility(uiState.hideStatusBar)
        if (!compatibility) lifecycleScope.launch {
            uiState.handwritingModelDownloaded = try {
                withContext(Dispatchers.IO) { handwritingEngine.isModelDownloaded() }
            } catch (cancel: kotlinx.coroutines.CancellationException) {
                throw cancel
            } catch (error: Exception) {
                android.util.Log.w("MathBoard", "Handwriting model unavailable", error)
                false
            } catch (error: LinkageError) {
                android.util.Log.w("MathBoard", "Handwriting library unavailable", error)
                false
            }
        }

        // 3. 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome, GeoGebra & Video Popups
        val composeChrome = ComposeView(this).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
            setContent {
                val active = workspace.ui.collectAsStateWithLifecycle().value
                androidx.compose.runtime.LaunchedEffect(active?.id, active?.title) { active?.let { this@MainActivity.title = it.title } }
                if (geometryOpen.value) DynamicGeometryDialog.Content(uiState.isDarkUi, { geometryOpen.value = false }) { b64, w, h ->
                    if (!canvasView.readOnlyReferenceMode) canvasView.addImageCard(b64, w, h)
                }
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
        if (workspace.comparison != null) toggleCompare()
        workspace.editing.value?.let { card ->
            if (canvasView.referenceTarget().geogebras.any { it === card }) onGeoGebraCardTapped(card) else geoGebraSidebar.exitCard()
        }
        if (savedInstanceState == null) handleIncomingIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (ready) handleIncomingIntent(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (!ready) return super.onKeyDown(keyCode, event)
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

    internal fun syncUiStateFromDoc() {
        uiState.room?.page()
        workspace.publish(uiState.activeTool)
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

    internal var splitRow: android.widget.LinearLayout? = null
    internal val jobs get() = workspace.backgrounds

    private fun dispatch(input:WorkspaceEvent):Unit = workspace.onEvent(input) { event ->
        when(event) {
            WorkspaceEvent.Compare -> performToggleCompare()
            WorkspaceEvent.Undo -> undo()
            WorkspaceEvent.Redo -> redo()
            WorkspaceEvent.Swap -> performSwapPanes()
            is WorkspaceEvent.Select -> selectNotebook(event.doc)
            is WorkspaceEvent.Tool -> selectTool(event.tool)
            is WorkspaceEvent.Copy -> performCopyAcross(event.whole)
            is WorkspaceEvent.Geo -> saveGeoCard(event.update)
            is WorkspaceEvent.Pane -> performChangePane(event.index,event.delta,event.book,event.lock)
        }
        uiState.activeTool
    }

    override fun toggleCompare() {
        if(uiState.room?.running==true) {
            android.widget.Toast.makeText(this,"请先退出协作房间",android.widget.Toast.LENGTH_SHORT).show()
            return
        }
        dispatch(WorkspaceEvent.Compare)
    }
    override fun changePane(i:Int, delta:Int, book:NotebookDoc?, lock:Boolean) = dispatch(WorkspaceEvent.Pane(i,delta,book,lock))
    override fun swapPanes() = dispatch(WorkspaceEvent.Swap)
    override fun copyAcross(whole:Boolean) = dispatch(WorkspaceEvent.Copy(whole))

    internal var backgroundJob: kotlinx.coroutines.Job?
        get() = workspace.background
        set(value) { workspace.background = value }

    internal val toolPrefs by lazy { settings.tools }

    override fun onSelectTool(tool: ToolType) = dispatch(WorkspaceEvent.Tool(tool))

    internal var jetpackInk: com.mathboard.nativeapp.canvas.JetpackInkLayer? = null
    override fun onStart() {
        super.onStart()
        if (!ready) return
        workspace.resume()
        if (!compatibility && jetpackInk == null) {
            jetpackInk = runCatching { com.mathboard.nativeapp.canvas.JetpackInkLayer(rootFrame) }
                .onFailure { android.util.Log.w("MathBoardInk", "Ink unavailable", it) }.getOrNull()
        }
        com.mathboard.nativeapp.canvas.JetpackInkMeshCache.enabled = jetpackInk != null
        if (!canvasView.readOnlyReferenceMode) canvasView.jetpackInk = jetpackInk
        uiState.desk.start()
    }

    override fun onStop() {
        if (!ready) return super.onStop()
        canvasView.jetpackInk = null
        jetpackInk?.release()
        jetpackInk = null
        if (!flushWrites()) android.util.Log.w("NotebookWrites", "Save still pending after 3 seconds")
        repository.backups.background()
        uiState.desk.stop()
        super.onStop()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            if (::canvasView.isInitialized) canvasView.trimPageCache()
            splitRow?.let { row ->
                for (i in 0 until row.childCount) (row.getChildAt(i) as? MathBoardCanvasView)?.trimPageCache()
            }
            com.mathboard.nativeapp.canvas.InkMeshStore.trim()
        }
        if (::localOcrEngine.isInitialized && level >= android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            localOcrEngine.trim()
        }
    }

    override fun onDestroy() {
        if (::localOcrEngine.isInitialized) localOcrEngine.close()
        if (!ready) return super.onDestroy()
        uiState.room?.stop()
        workspace.detach()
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

    override fun onSelectColor(color: Int) = selectColor(color)
    override fun onLassoMode(mode: LassoMode) = lassoMode(mode)
    override fun onChangeWidth(width: Float) = changeWidth(width)
    override fun onChangePenNibStyle(style: PenNibStyle) = changePenNibStyle(style)
    override fun onChangePenPressure(sensitivity: Float) = changePenPressure(sensitivity)
    override fun onChangePencilGrade(grade: PencilGrade) = changePencilGrade(grade)
    override fun onTogglePencilTilt(enabled: Boolean) = togglePencilTilt(enabled)
    override fun onChangeHighlighterWidth(width: Float) = changeHighlighterWidth(width)
    override fun onChangeHighlighterAlpha(alpha: Int) = changeHighlighterAlpha(alpha)
    override fun onStraightHighlighter(enabled: Boolean) = straightHighlighter(enabled)
    override fun onChangeEraserMode(mode: EraserMode) = changeEraserMode(mode)
    override fun onChangeEraserRadius(radius: Float) = changeEraserRadius(radius)
    override fun onToggleEraserHighlighterOnly(enabled: Boolean) = toggleEraserHighlighterOnly(enabled)
    override fun onChangeLaserMode(mode: LaserMode) = changeLaserMode(mode)
    override fun onChangeLaserColor(color: Int) = changeLaserColor(color)
    override fun onChangeLaserRadius(radius: Float) = changeLaserRadius(radius)
    override fun onChangeLaserDuration(durationMs: Int) = changeLaserDuration(durationMs)
    override fun onToggleAutoStraighten(enabled: Boolean) = toggleAutoStraighten(enabled)
    override fun onShapeStyle(dashed: Boolean, filled: Boolean, doubleArrow: Boolean) = shapeStyle(dashed, filled, doubleArrow)
    override fun onClearPageHandwriting() = clearPageHandwriting()
    override fun onToggleStylusOnly(enabled: Boolean) = toggleStylusOnly(enabled)

    override fun onSelectCanvasMode(mode: CanvasMode) = selectCanvasMode(mode)
    override fun onSelectPaperStyle(style: PaperStyle) = selectPaperStyle(style)
    override fun onApplyTemplate() = applyTemplate()
    override fun onSelectPaperTheme(theme: PaperTheme) = selectPaperTheme(theme)
    override fun onUndo() = dispatch(WorkspaceEvent.Undo)
    override fun onRedo() = dispatch(WorkspaceEvent.Redo)
    override fun onResetZoom() = resetZoom()
    override fun onToggleBookmark() = toggleBookmark()
    override fun onNavigatePage(delta: Int) = navigatePage(delta)
    override fun onJumpToPage(idx: Int) = jumpToPage(idx)
    override fun onAddPage() = addPage()
    override fun onPagePull(percent: Int) = pagePull(percent)
    override fun onPullReleased() = pullReleased()
    override fun onDeletePage(idx: Int) = deletePage(idx)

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

    private val geometryOpen = androidx.compose.runtime.mutableStateOf(false)
    override fun onOpenDynamicGeo() { geometryOpen.value = true }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (ready && hasFocus) applySystemBarsVisibility(uiState.hideStatusBar)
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
        settings.general
            .edit()
            .putBoolean("hide_status_bar", hide)
            .apply()
        applySystemBarsVisibility(hide)
    }

    override fun onRunOcr() = runOcr()
    override fun onToggleUseLocalFormulaOcr(useLocal: Boolean) = toggleUseLocalFormulaOcr(useLocal)
    override fun onDownloadLocalFormulaModel() = downloadLocalFormulaModel()
    override fun onCancelLocalFormulaModel() = cancelLocalFormulaModel()
    override fun onDeleteLocalFormulaModel() = deleteLocalFormulaModel()
    override fun onDownloadHandwritingModel() = downloadHandwritingModel()
    override fun onDeleteHandwritingModel() = deleteHandwritingModel()
    override fun onConvertHandwritingToText() = convertHandwritingToText()
    override fun onReplaceStrokesWithFormula(latex: String, bgColor: Int) = replaceStrokesWithFormula(latex, bgColor)
    override fun onReplaceStrokesWithText(text: String) = replaceStrokesWithText(text)
    override fun onInsertTextNearStrokes(text: String) = insertTextNearStrokes(text)

    override fun onScaleSelection(factor: Float) = scaleSelection(factor)
    override fun onDuplicateSelection() = duplicateSelection()
    override fun onDeleteSelection() = deleteSelection()
    override fun onEditSelectedCard() = editSelectedCard()
    override fun onPlaySelectedVideo() = playSelectedVideo()
    override fun onReplaceSelectedVideoCover() = replaceSelectedVideoCover()
    override fun onSendSelectionToGeoGebra() = sendSelectionToGeoGebra()
    override fun onInsertFormulaBlocks(rawLatex: String, bgColor: Int) = insertFormulaBlocks(rawLatex, bgColor)
    override fun onUpdateFormulaCard(id: String, newLatex: String, bgColor: Int) = updateFormulaCard(id, newLatex, bgColor)
    override fun onSendLatexToGeoGebra(latex: String) = sendLatexToGeoGebra(latex)
    override fun onSaveGraph(card: GraphCard) = saveGraph(card)
    override fun onEditGraph() = editGraph()
    override fun onInsertTextAt(worldX: Float, worldY: Float, text: String) = insertTextAt(worldX, worldY, text)
    override fun onInsertTextCenter(text: String) = insertTextCenter(text)
    override fun onUpdateTextCard(id: String, newText: String) = updateTextCard(id, newText)

    override fun onPickGalleryImage() {
        importImageLauncher.launch(arrayOf("image/*"))
    }

    override fun onPickLocalVideo() {
        pickLocalVideoLauncher.launch(arrayOf("video/*"))
    }

    override fun onSmartClipboardPaste() = smartClipboardPaste()
    override fun onInsertVideoUrl(url: String, timestamp: String) = insertVideoUrl(url, timestamp)
    override fun onInsertVideoSnapshot(bmp: Bitmap) = insertVideoSnapshot(bmp)
    override fun onOpenExternalUrl(url: String) = openExternalUrl(url)

    override fun onImportPdf() { if (splitRow != null) toggleCompare(); importPdfLauncher.launch(arrayOf("application/pdf")) }
    internal var keepPdfTapes = true
    override fun onExportPdf() { exportPdfLauncher.launch("${currentDoc.title}.pdf") }
    override fun onExportPng() { exportPngLauncher.launch("${currentDoc.title}-P${currentDoc.activePageIndex + 1}.png") }
    override fun onExportMathNote() { exportMathNoteLauncher.launch("${currentDoc.title}.mathnote") }
    override fun onImportMathNote() { importMathNoteLauncher.launch(arrayOf("application/json", "*/*")) }

    override fun onCurrentNotebook(): NotebookDoc = currentDoc

    override fun onSelectNotebook(doc: NotebookDoc) = dispatch(WorkspaceEvent.Select(doc))
    override fun onCreateNotebook(count: Int) = createNotebook(count)
    override suspend fun onDuplicateNotebook(docId: String) = duplicateNotebook(docId)
    override fun onDeleteNotebook(docId: String) = deleteNotebook(docId)
    override fun onRenameNotebook(title: String, subject: String) = renameNotebook(title, subject)

    override fun onAddQuickColor(color: Int) = addQuickColor(color)
    override fun onRemoveQuickColor(color: Int) = removeQuickColor(color)

    override fun onCaptureCanvasSnapshot(): Bitmap? = runCatching { canvasView.captureForAssistant(false) }.getOrNull()
    override fun onCaptureSelectionSnapshot(): Bitmap? = runCatching { canvasView.captureForAssistant(true) }.getOrNull()

    override fun onRequestMicPermission() {
        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
    }

    override suspend fun onSyncPush(url: String): String = syncPush(url)
    override suspend fun onSyncPull(url: String): String = syncPull(url)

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

    internal var openCardJob: kotlinx.coroutines.Job? = null
    override fun onGeoGebraCardTapped(card: GeoGebraCard) = geoGebraCardTapped(card)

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
        persistPageEdit()
    }

    override fun onStrokeAppended() = persistPageEdit(true)

    private fun persistPageEdit(appended:Boolean=false) {
        uiState.room?.changed(appended)
        uiState.compare?.let {
            val peer = paneBoard(1-it.active.ordinal)
            if (it.left.doc === it.right.doc) peer.invalidateCachedPage(canvasView.referenceTarget().id)
            if (peer.referenceTarget() === canvasView.referenceTarget()) peer.invalidatePeerHistory()
        }
        writes.requestPage(currentDoc,canvasView.referenceTarget(),appended)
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
        uiState.hasSelectedHandwriting = hasSelection && canvasView.hasSelectedHandwriting()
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
