package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.graphics.Color as AndroidColor
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.Toast
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.LassoMode
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.OfflineOcrRouter
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import com.mathboard.nativeapp.storage.NativePdfEngine
import com.mathboard.nativeapp.storage.NotebookRepository
import com.mathboard.nativeapp.ui.DynamicGeometryDialog
import com.mathboard.nativeapp.ui.gemini.AiWindowMode
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceOverlay
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MainActivity.openWorkspace(savedInstanceState: Bundle?) {
    prepareWindow()
    restoreWorkspace(savedInstanceState)
    mountBoard()
    bindGeometry()
    restorePreferences()
    mountChrome()
    if (savedInstanceState == null) handleIncomingIntent(intent)
}

private fun MainActivity.prepareWindow() {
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
}

private fun MainActivity.restoreWorkspace(savedInstanceState: Bundle?) {
    repository = NotebookRepository(applicationContext)
    pdfEngine = NativePdfEngine(this, repository)
    ocrClient = OnlineOcrClient(this)
    localOcrEngine = OfflineOcrRouter(this)
    orcaLanClient = OrcaLanRpcClient(com.mathboard.nativeapp.network.OrcaPreferences(this))
    orcaClient = OrcaAiClient(ocrClient, orcaLanClient, settings)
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
}

private fun MainActivity.mountBoard() {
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
        listener = this@mountBoard
    }
    rootFrame.addView(canvasView)
    uiState.room = com.mathboard.nativeapp.collab.CollabSessionController(RoomWorkspace(this))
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
}

private fun MainActivity.bindGeometry() {
    // 2. 100% Offline Bundled GeoGebra 5.4 Controller (hosted inside Gemini-style GeoGebraWindowHost!)
    geoGebraSidebar = GeoGebraSidebarController(
        context = this,
        onInsertPngToCanvas = { b64 ->
            canvasView.addImageCard(b64, 520f, 360f)
            writes.request(currentDoc)
        },
        onRequestImportGgb = { launchers.importGgbLauncher.launch(arrayOf("application/vnd.geogebra.file", "application/zip", "*/*")) },
        onRequestExportGgb = { b64 ->
            pendingExportGgbBase64 = b64
            launchers.exportGgbLauncher.launch("${currentDoc.title}-GeoGebra.ggb")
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
}

private fun MainActivity.restorePreferences() {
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
}

private fun MainActivity.mountChrome() {
    // 3. 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome, GeoGebra & Video Popups
    val composeChrome = ComposeView(this).apply {
        setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
        layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        )
        setContent {
            val active = workspace.ui.collectAsStateWithLifecycle().value
            androidx.compose.runtime.LaunchedEffect(active?.id, active?.title) { active?.let { this@mountChrome.title = it.title } }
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
                actions = this@mountChrome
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
}

private class RoomWorkspace(private val activity: MainActivity) : com.mathboard.nativeapp.collab.CollabWorkspace {
    override val context get() = activity.applicationContext
    override val comparing get() = activity.uiState.compare != null
    override val canvasView get() = activity.canvasView
    override val pdfEngine get() = activity.pdfEngine
    override val repository get() = activity.repository
    override val writes get() = activity.writes
    override var currentDoc: com.mathboard.nativeapp.model.NotebookDoc
        get() = activity.currentDoc
        set(value) { activity.currentDoc = value }
    override fun loadActivePageIntoCanvas(resetView: Boolean) = activity.loadActivePageIntoCanvas(resetView)
    override fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean) = activity.onHistoryChanged(canUndo, canRedo)
}
