package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.content.Intent
import android.os.Build
import android.view.Display
import android.view.KeyEvent
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal fun MainActivity.syncUiStateFromDoc() {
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


internal fun MainActivity.dispatch(input:WorkspaceEvent):Unit = workspace.onEvent(input) { event ->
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


internal fun MainActivity.applySystemBarsVisibility(hideStatus: Boolean) {
    val controller = WindowCompat.getInsetsController(window, window.decorView) ?: return
    controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    if (hideStatus) {
        controller.hide(WindowInsetsCompat.Type.statusBars())
    } else {
        controller.show(WindowInsetsCompat.Type.statusBars())
    }
}


internal fun MainActivity.handleIncomingIntent(intent: Intent?) {
    if (intent?.action == Intent.ACTION_ASSIST || intent?.getBooleanExtra(MainActivity.EXTRA_OPEN_GEMINI_OVERLAY, false) == true) {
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


internal fun MainActivity.lockHighRefreshRate() {
    runCatching {
        val d: Display? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        val best = d?.supportedModes?.maxByOrNull { it.refreshRate } ?: return
        val lp = window.attributes
        lp.preferredDisplayModeId = best.modeId
        lp.preferredRefreshRate = best.refreshRate
        window.attributes = lp
    }
}

internal fun MainActivity.persistPageEdit(appended:Boolean=false) {
    uiState.room?.changed(appended)
    uiState.compare?.let {
        val peer = paneBoard(1-it.active.ordinal)
        if (it.left.doc === it.right.doc) peer.invalidateCachedPage(canvasView.referenceTarget().id)
        if (peer.referenceTarget() === canvasView.referenceTarget()) peer.invalidatePeerHistory()
    }
    writes.requestPage(currentDoc,canvasView.referenceTarget(),appended)
}

internal fun MainActivity.handleShortcut(keyCode: Int, event: KeyEvent): Boolean {
    if (uiState.compare != null && (canvasView.readOnlyReferenceMode || keyCode == KeyEvent.KEYCODE_F11)) return false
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
    return false
}
