package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import android.widget.FrameLayout
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.canvas.MathBoardCanvasView
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.ToolType
import com.mathboard.nativeapp.ui.gemini.GeminiWorkspaceActions
import com.mathboard.nativeapp.ui.gemini.SplitCompareState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MainActivity.performToggleCompare() {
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
        workspace.comparison = null
        uiState.compare = null
        canvasView.panePage = null
        canvasView.readOnlyReferenceMode = false
        canvasView.jetpackInk = jetpackInk
        canvasView.inkRenderer = frontInk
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
    val state = workspace.comparison ?: SplitCompareState(currentDoc,currentDoc,(currentDoc.activePageIndex-1).coerceAtLeast(0))
    workspace.comparison = state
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
    focusPane(state.active.ordinal)
}

internal fun MainActivity.paneBoard(i:Int) = splitRow!!.getChildAt(i) as MathBoardCanvasView
internal fun MainActivity.pane(i:Int) = uiState.compare!!.let { if(i==0) it.left else it.right }
internal fun MainActivity.side(i:Int) = SplitCompareState.Side.entries[i]

internal fun MainActivity.bindPane(i:Int) {
    val p = pane(i)
    val board = paneBoard(i)
    val page = p.doc.pages[p.pageIndex]
    board.listener = null
    board.panePage = page
    board.readOnlyReferenceMode = p.readOnly
    board.bindDocument(p.doc)
    jobs.remove(System.identityHashCode(board))?.cancel()
    if (page.pdfFileName != null || page.artwork != null) jobs[System.identityHashCode(board)] = lifecycleScope.launch {
        val bmp = withContext(Dispatchers.IO) { pdfEngine.background(page,1600,2260) }
        if (board.panePage === page) board.updatePdfBackground(bmp)
    }
}

internal fun MainActivity.focusPane(i:Int) {
    val state = uiState.compare ?: return
    state.activate(side(i))
    if (canvasView !== paneBoard(i)) {
        uiState.insertOpen = false
        uiState.activeSheet = null
        uiState.activeToolSettingsTarget = null
    }
    paneBoard(1-i).jetpackInk = null
    paneBoard(1-i).inkRenderer = null
    paneBoard(1-i).listener = null
    canvasView = paneBoard(i)
    canvasView.jetpackInk = if (pane(i).readOnly) null else jetpackInk
    canvasView.inkRenderer = if (pane(i).readOnly) null else frontInk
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

internal fun MainActivity.performChangePane(i:Int, delta:Int, book:NotebookDoc?, lock:Boolean) {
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

internal fun MainActivity.performSwapPanes() {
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

internal fun MainActivity.performCopyAcross(whole:Boolean) {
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

internal fun MainActivity.loadActivePageIntoCanvas(resetView: Boolean) {
    canvasView.bindDocument(currentDoc, null, resetView)
    syncUiStateFromDoc()
    loadBackground()
}

internal fun MainActivity.loadBackground() {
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
