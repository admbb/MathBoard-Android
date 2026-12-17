package com.mathboard.nativeapp

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.geo.GeoGebraSidebarController
import com.mathboard.nativeapp.math.MathExpressionEngine
import com.mathboard.nativeapp.math.NativeMathRenderer
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.GraphCard
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.model.VideoCard
import com.mathboard.nativeapp.network.LanSyncClient
import com.mathboard.nativeapp.network.OnlineOcrClient
import com.mathboard.nativeapp.network.OrcaAiClient
import com.mathboard.nativeapp.network.VideoCoverResolver
import com.mathboard.nativeapp.storage.NativePdfEngine
import com.mathboard.nativeapp.storage.NotebookRepository
import com.mathboard.nativeapp.ui.DynamicGeometryDialog
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceActions
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceOverlay
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceState
import com.mathboard.nativeapp.ui.gemini.WorkspaceSheet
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
    private lateinit var pdfEngine: NativePdfEngine
    private lateinit var ocrClient: OnlineOcrClient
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
    private val importPdfLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importPdfFromUri(uri) }
    private val exportPdfLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri -> if (uri != null) exportPdfToUri(uri) }
    private val exportPngLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri -> if (uri != null) exportCurrentPagePng(uri) }
    private val importImageLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importImageFromUri(uri) }
    private val exportMathNoteLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> if (uri != null) exportMathNoteToUri(uri) }
    private val importMathNoteLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importMathNoteFromUri(uri) }
    private val importGgbLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) importGgbFromUri(uri) }
    private val exportGgbLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.geogebra.file")) { uri ->
        val b64 = pendingExportGgbBase64
        pendingExportGgbBase64 = null
        if (uri != null && !b64.isNullOrBlank()) exportGgbToUri(uri, b64)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        lockHighRefreshRate()
        window.addFlags(WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        NativeMathRenderer.initFonts(this)

        repository = NotebookRepository(this)
        pdfEngine = NativePdfEngine(this, repository)
        ocrClient = OnlineOcrClient(this)
        orcaClient = OrcaAiClient(ocrClient)
        lanSyncClient = LanSyncClient(this)
        currentDoc = repository.listNotebooks().first()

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

        // 2. 100% Unified Android Gemini Jetpack Compose + Material 3 Chrome & All Sheets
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
                    ocrClient = ocrClient,
                    lanSyncClient = lanSyncClient,
                    actions = this@MainActivity
                )
            }
        }
        rootFrame.addView(composeChrome)

        // 3. 100% Offline Bundled GeoGebra 5.4 Split Sidebar (lazily initialized on demand)
        geoGebraSidebar = GeoGebraSidebarController(
            context = this,
            onInsertPngToCanvas = { b64 ->
                canvasView.addImageCard(b64, 520f, 360f)
                repository.save(currentDoc)
            },
            onRequestImportGgb = { importGgbLauncher.launch(arrayOf("application/vnd.geogebra.file", "application/zip", "*/*")) },
            onRequestExportGgb = { b64 ->
                pendingExportGgbBase64 = b64
                exportGgbLauncher.launch("${currentDoc.title}-GeoGebra.ggb")
            },
            onOpenOfflineGeoFallback = { onOpenDynamicGeo() }
        )
        geoGebraSidebar.attachTo(rootFrame)

        setContentView(rootFrame)

        ViewCompat.setOnApplyWindowInsetsListener(rootFrame) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            geoGebraSidebar.applyTopBottomInsets(bars.top, bars.bottom)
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
        if (event.isCtrlPressed) {
            when (keyCode) {
                KeyEvent.KEYCODE_Z -> { if (event.isShiftPressed) onRedo() else onUndo(); return true }
                KeyEvent.KEYCODE_Y -> { onRedo(); return true }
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
        uiState.docTitle = currentDoc.title
        uiState.docSubject = currentDoc.subject
        uiState.pageIndex = currentDoc.activePageIndex
        uiState.pageCount = currentDoc.pages.size
        uiState.isBookmarked = page.bookmarked
        uiState.canvasMode = currentDoc.mode
        uiState.paperStyle = page.paperStyle
        uiState.paperTheme = currentDoc.paperTheme
        uiState.geoGebraOpen = geoGebraSidebar.isVisible
        geoGebraSidebar.darkTheme = currentDoc.paperTheme.isDark

        WindowCompat.getInsetsController(window, window.decorView)?.apply {
            isAppearanceLightStatusBars = !currentDoc.paperTheme.isDark
            isAppearanceLightNavigationBars = !currentDoc.paperTheme.isDark
        }
    }

    private fun loadActivePageIntoCanvas(resetView: Boolean) {
        val page = currentDoc.currentPage()
        if (page.pdfFileName != null) {
            lifecycleScope.launch(Dispatchers.IO) {
                val bmp = pdfEngine.renderPdfPageBitmap(page.pdfFileName!!, page.pdfPageIndex, 1600, 2260)
                withContext(Dispatchers.Main) {
                    canvasView.bindDocument(currentDoc, bmp, resetView)
                    syncUiStateFromDoc()
                }
            }
        } else {
            canvasView.bindDocument(currentDoc, null, resetView)
            syncUiStateFromDoc()
        }
    }

    // =========================================================================
    // GeminiWorkspaceActions implementation
    // =========================================================================

    override fun onSelectTool(tool: ToolType) {
        uiState.activeTool = tool
        canvasView.activeTool = tool
        if (tool == ToolType.HAND) {
            Toast.makeText(this, "移动模式：点击公式/图片可直接拖动，拖蓝点缩放", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onSelectColor(color: Int) {
        uiState.activeColor = color
        canvasView.activeColor = color
    }

    override fun onChangeWidth(width: Float) {
        uiState.activeWidth = width
        canvasView.activeWidth = width
    }

    override fun onToggleAutoStraighten(enabled: Boolean) {
        uiState.autoStraighten = enabled
        canvasView.autoStraightenLine = enabled
    }

    override fun onToggleStylusOnly(enabled: Boolean) {
        uiState.stylusOnly = enabled
        canvasView.palmRejection.stylusOnlyWriting = enabled
    }

    override fun onSelectCanvasMode(mode: CanvasMode) {
        currentDoc.mode = mode
        repository.save(currentDoc)
        canvasView.invalidate()
        syncUiStateFromDoc()
    }

    override fun onSelectPaperStyle(style: PaperStyle) {
        currentDoc.currentPage().paperStyle = style
        repository.save(currentDoc)
        canvasView.invalidate()
        syncUiStateFromDoc()
    }

    override fun onSelectPaperTheme(theme: PaperTheme) {
        currentDoc.paperTheme = theme
        repository.save(currentDoc)
        canvasView.invalidate()
        syncUiStateFromDoc()
    }

    override fun onUndo() { canvasView.undo() }
    override fun onRedo() { canvasView.redo() }
    override fun onResetZoom() { canvasView.resetZoom() }

    override fun onToggleBookmark() {
        currentDoc.currentPage().bookmarked = !currentDoc.currentPage().bookmarked
        repository.save(currentDoc)
        syncUiStateFromDoc()
    }

    override fun onNavigatePage(delta: Int) {
        val next = (currentDoc.activePageIndex + delta).coerceIn(0, currentDoc.pages.lastIndex)
        if (next == currentDoc.activePageIndex) return
        currentDoc.activePageIndex = next
        repository.save(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onJumpToPage(idx: Int) {
        if (idx !in currentDoc.pages.indices) return
        currentDoc.activePageIndex = idx
        repository.save(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onAddPage() {
        val style = currentDoc.currentPage().paperStyle
        currentDoc.pages.add(currentDoc.activePageIndex + 1, NotePage(paperStyle = style))
        currentDoc.activePageIndex += 1
        repository.save(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onDeletePage(idx: Int) {
        if (currentDoc.pages.size <= 1 || idx !in currentDoc.pages.indices) return
        currentDoc.pages.removeAt(idx)
        currentDoc.activePageIndex = currentDoc.activePageIndex.coerceIn(0, currentDoc.pages.lastIndex)
        repository.save(currentDoc)
        loadActivePageIntoCanvas(resetView = false)
    }

    override fun onToggleGeoGebra() {
        geoGebraSidebar.toggle()
        uiState.geoGebraOpen = geoGebraSidebar.isVisible
    }

    override fun onOpenDynamicGeo() {
        DynamicGeometryDialog.show(this, uiState.isDarkUi) { b64, w, h ->
            canvasView.addImageCard(b64, w, h)
            repository.save(currentDoc)
        }
    }

    override fun onToggleFocusMode() {
        uiState.focusMode = !uiState.focusMode
    }

    override fun onRunOcr() {
        val targeted = canvasView.hasSelection()
        Toast.makeText(this, if (targeted) "正在识别选区公式…" else "正在识别当前页手写公式…", Toast.LENGTH_SHORT).show()
        val bmp = canvasView.exportSelectionOrPageBitmap()
        lifecycleScope.launch {
            try {
                val latex = ocrClient.recognizeBitmap(bmp)
                canvasView.addFormulaCard(latex)
                repository.save(currentDoc)
                uiState.ocrResultLatex = latex
                uiState.activeSheet = WorkspaceSheet.OCR_RESULT
            } catch (e: Throwable) {
                Toast.makeText(this@MainActivity, e.message ?: "识别失败", Toast.LENGTH_LONG).show()
            } finally {
                bmp.recycle()
            }
        }
    }

    override fun onScaleSelection(factor: Float) {
        canvasView.scaleSelection(factor)
    }

    override fun onDeleteSelection() {
        canvasView.deleteSelection()
    }

    override fun onSendSelectionToGeoGebra() {
        val latex = canvasView.getSelectedFormulaLatex()
        if (!latex.isNullOrBlank()) {
            geoGebraSidebar.sendLatexToGeoGebra(latex)
            uiState.geoGebraOpen = geoGebraSidebar.isVisible
        } else {
            Toast.makeText(this, "请先选中一个 LaTeX 公式卡片再发送到 GeoGebra", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInsertFormulaBlocks(rawLatex: String) {
        val blocks = splitMultiBlockLatex(rawLatex)
        blocks.forEach { canvasView.addFormulaCard(it) }
        repository.save(currentDoc)
        if (blocks.size > 1) Toast.makeText(this, "已插入 ${blocks.size} 个 KaTeX 公式卡片", Toast.LENGTH_SHORT).show()
    }

    override fun onSendLatexToGeoGebra(latex: String) {
        geoGebraSidebar.sendLatexToGeoGebra(latex)
        uiState.geoGebraOpen = geoGebraSidebar.isVisible
    }

    override fun onInsertGraphExpressions(exprs: List<String>) {
        runCatching {
            exprs.forEach { MathExpressionEngine.parse(it) }
            val card = GraphCard(x = 110f, y = 140f, expressions = exprs, title = "y = ${exprs.joinToString(", ")}")
            canvasView.addGraphCard(card)
            repository.save(currentDoc)
        }.onFailure {
            Toast.makeText(this, "表达式解析失败：${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onInsertTextAt(worldX: Float, worldY: Float, text: String) {
        canvasView.addTextCard(worldX, worldY, text)
        repository.save(currentDoc)
    }

    override fun onInsertTextCenter(text: String) {
        canvasView.addTextCard(100f, 150f, text)
        repository.save(currentDoc)
    }

    override fun onPickGalleryImage() {
        importImageLauncher.launch(arrayOf("image/*"))
    }

    override fun onInsertVideoUrl(url: String, timestamp: String) {
        Toast.makeText(this, "正在解析视频封面…", Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            try {
                canvasView.addVideoCard(videoResolver.resolveToCard(url, timestamp))
                repository.save(currentDoc)
                Toast.makeText(this@MainActivity, "已插入视频卡片（移动模式可拖动/缩放/轻点播放）", Toast.LENGTH_SHORT).show()
            } catch (e: Throwable) {
                Toast.makeText(this@MainActivity, e.message ?: "视频解析失败", Toast.LENGTH_LONG).show()
            }
        }
    }

    override fun onImportPdf() { importPdfLauncher.launch(arrayOf("application/pdf")) }
    override fun onExportPdf() { exportPdfLauncher.launch("${currentDoc.title}.pdf") }
    override fun onExportPng() { exportPngLauncher.launch("${currentDoc.title}-P${currentDoc.activePageIndex + 1}.png") }
    override fun onExportMathNote() { exportMathNoteLauncher.launch("${currentDoc.title}.mathnote") }
    override fun onImportMathNote() { importMathNoteLauncher.launch(arrayOf("application/json", "*/*")) }

    override fun onListNotebooks(): List<NotebookDoc> = repository.listNotebooks()
    override fun onCurrentNotebook(): NotebookDoc = currentDoc

    override fun onSelectNotebook(doc: NotebookDoc) {
        currentDoc = doc
        loadActivePageIntoCanvas(resetView = true)
    }

    override fun onCreateNotebook() {
        val count = repository.listNotebooks().size
        val fresh = NotebookDoc(title = "数学笔记 ${count + 1}")
        repository.save(fresh)
        currentDoc = fresh
        loadActivePageIntoCanvas(resetView = true)
    }

    override fun onDeleteNotebook(docId: String) {
        repository.delete(docId)
    }

    override fun onRenameNotebook(title: String, subject: String) {
        if (title.isNotEmpty()) currentDoc.title = title
        if (subject.isNotEmpty()) currentDoc.subject = subject
        repository.save(currentDoc)
        syncUiStateFromDoc()
    }

    override fun onCaptureCanvasSnapshot(): Bitmap? = runCatching { canvasView.exportCurrentPageBitmap() }.getOrNull()
    override fun onCaptureSelectionSnapshot(): Bitmap? = runCatching { canvasView.exportSelectionOrPageBitmap() }.getOrNull()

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
            val pulled = repository.importDocFromJsonString(lanSyncClient.pullNotebookJson(currentDoc.id))
            withContext(Dispatchers.Main) {
                currentDoc = pulled
                loadActivePageIntoCanvas(resetView = false)
            }
            "已拉取最新笔记"
        }.getOrElse { it.message ?: "拉取失败" }
    }

    // =========================================================================
    // SAF File Interop & Helpers
    // =========================================================================

    private fun splitMultiBlockLatex(raw: String): List<String> {
        val displayMatches = Regex("\\$\\$([\\s\\S]+?)\\$\\$").findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.toList()
        if (displayMatches.isNotEmpty()) return displayMatches
        val paragraphs = raw.split(Regex("\\n\\s*\\n")).map { it.trim().trim('$') }.filter { it.isNotEmpty() }
        return if (paragraphs.size > 1) paragraphs else listOf(raw.trim().trim('$'))
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_ASSIST || intent?.getBooleanExtra(EXTRA_OPEN_GEMINI_OVERLAY, false) == true) {
            uiState.aiInitialIncludeCanvas = false
            uiState.showGeminiAi = true
            return
        }
        val uri = intent?.data ?: return
        if (intent.action == Intent.ACTION_VIEW) {
            val mime = contentResolver.getType(uri).orEmpty()
            val str = uri.toString()
            when {
                mime.contains("pdf") || str.endsWith(".pdf", ignoreCase = true) -> importPdfFromUri(uri)
                str.endsWith(".ggb", ignoreCase = true) -> importGgbFromUri(uri)
                else -> importMathNoteFromUri(uri)
            }
        }
    }

    private fun importGgbFromUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("无法读取 .ggb")
                withContext(Dispatchers.Main) {
                    geoGebraSidebar.loadGgbBytes(bytes)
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
        val bmp = canvasView.exportCurrentPageBitmap()
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                contentResolver.openOutputStream(uri)?.use { out -> bmp.compress(Bitmap.CompressFormat.PNG, 96, out); out.flush() }
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "已导出当前页高清 PNG", Toast.LENGTH_SHORT).show() }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "PNG 导出失败：${e.message}", Toast.LENGTH_LONG).show() }
            } finally { bmp.recycle() }
        }
    }

    private fun importImageFromUri(uri: Uri) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val rawBytes = contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IllegalStateException("无法读取图片")
                val orig = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: throw IllegalStateException("图片格式不支持")
                val maxSide = 1400f
                val scale = if (max(orig.width, orig.height) > maxSide) maxSide / max(orig.width, orig.height) else 1f
                val scaled = if (scale < 1f) Bitmap.createScaledBitmap(orig, (orig.width * scale).roundToInt(), (orig.height * scale).roundToInt(), true).also { orig.recycle() } else orig
                val baos = ByteArrayOutputStream(); scaled.compress(Bitmap.CompressFormat.PNG, 92, baos)
                val aspect = scaled.width.toFloat() / max(1, scaled.height).toFloat(); scaled.recycle()
                val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
                withContext(Dispatchers.Main) {
                    canvasView.addImageCard(b64, 460f, (460f / aspect).coerceIn(180f, 640f))
                    repository.save(currentDoc)
                    Toast.makeText(this@MainActivity, "已插入图片（切到底部「移动」工具可拖动和缩放）", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Throwable) {
                withContext(Dispatchers.Main) { Toast.makeText(this@MainActivity, "图片插入失败：${e.message}", Toast.LENGTH_LONG).show() }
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
        repository.save(currentDoc)
    }

    override fun onZoomChanged(zoomPercent: Int) {
        uiState.zoomPercent = zoomPercent
    }

    override fun onHistoryChanged(canUndo: Boolean, canRedo: Boolean) {
        uiState.canUndo = canUndo
        uiState.canRedo = canRedo
    }

    override fun onSelectionChanged(hasSelection: Boolean) {
        uiState.hasSelection = hasSelection
    }

    override fun onRequestTextInsert(worldX: Float, worldY: Float) {
        uiState.textInsertWorldPoint = Pair(worldX, worldY)
        uiState.activeSheet = WorkspaceSheet.TEXT_INSERT
    }

    override fun onVideoCardTapped(video: VideoCard) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(video.sourceUrl))) }
            .onFailure { Toast.makeText(this, "无法打开链接：${video.sourceUrl}", Toast.LENGTH_SHORT).show() }
    }
}
