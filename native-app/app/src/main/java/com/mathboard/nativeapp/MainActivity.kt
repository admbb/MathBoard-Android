package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.content.Intent
import android.graphics.Color as AndroidColor
import android.os.Bundle
import android.view.KeyEvent
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import com.mathboard.nativeapp.ink.HandwritingToTextEngine
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.OfflineOcrRouter
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.OrcaLanRpcClient
import com.mathboard.nativeapp.network.VideoCoverResolver
import com.mathboard.nativeapp.storage.NativePdfEngine
import com.mathboard.nativeapp.storage.NotebookRepository
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceActions
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceState

/** Window, activity results and workspace action routing. */
class MainActivity private constructor(coordinator: WorkspaceCoordinator) : AppCompatActivity(),
    MathBoardCanvasView.Listener by coordinator, GeminiWorkspaceActions by coordinator {
    constructor() : this(WorkspaceCoordinator())
    init { coordinator.host = this }
    internal val launchers = WorkspaceLaunchers(this)
    internal val replaceVideoCoverLauncher get() = launchers.replaceVideoCoverLauncher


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
    internal lateinit var pdfEngine: NativePdfEngine
    internal lateinit var ocrClient: OnlineOcrClient
    internal lateinit var localOcrEngine: OfflineOcrRouter
    internal val handwritingEngine by lazy { HandwritingToTextEngine(applicationContext) }
    internal lateinit var orcaLanClient: OrcaLanRpcClient
    internal lateinit var orcaClient: OrcaAiClient
    internal lateinit var lanSyncClient: LanSyncClient
    internal lateinit var geoGebraSidebar: GeoGebraSidebarController
    internal val videoResolver by lazy { VideoCoverResolver() }

    internal val settings by lazy { SettingsRepository(this) }
    internal val uiState by lazy { GeminiWorkspaceState() }
    internal var ready = false
    internal var compatibility = false
    private val recovery by lazy { StartupRecovery(this) }
    internal var currentDoc: NotebookDoc
        get() = workspace.currentDoc
        set(value) { uiState.room?.switching(value); workspace.currentDoc = value }
    internal var pendingExportGgbBase64: String? = null
    internal var pendingArtDoc: String? = null
    internal var pendingCover = false
    override fun onSaveInstanceState(outState: Bundle) {
        if (ready) workspace.checkpoint()
        outState.putBoolean("compatibility", compatibility)
        outState.putBoolean("recoveryScreen", !ready)
        outState.putString("artDoc", pendingArtDoc)
        outState.putBoolean("coverImport", pendingCover)
        super.onSaveInstanceState(outState)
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (ready) handleIncomingIntent(intent)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean =
        (ready && handleShortcut(keyCode, event)) || super.onKeyDown(keyCode, event)

    internal var splitRow: android.widget.LinearLayout? = null
    internal val jobs get() = workspace.backgrounds

    internal var backgroundJob: kotlinx.coroutines.Job?
        get() = workspace.background
        set(value) { workspace.background = value }

    internal val toolPrefs by lazy { settings.tools }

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
        canvasView.prefetchVisiblePages()
        splitRow?.let { row ->
            for (i in 0 until row.childCount) {
                val peer = row.getChildAt(i) as? MathBoardCanvasView ?: continue
                if (peer !== canvasView) peer.prefetchVisiblePages()
            }
        }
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
    internal val geometryOpen = androidx.compose.runtime.mutableStateOf(false)
    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (ready && hasFocus) applySystemBarsVisibility(uiState.hideStatusBar)
    }

    internal var keepPdfTapes = true
    internal var openCardJob: kotlinx.coroutines.Job? = null
}
