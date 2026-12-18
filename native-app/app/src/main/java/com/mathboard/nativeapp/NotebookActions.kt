package com.mathboard.nativeapp

import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.model.snapshot
import android.widget.Toast
import androidx.lifecycle.lifecycleScope
import com.mathboard.nativeapp.model.CanvasMode
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperStyle
import com.mathboard.nativeapp.model.PaperTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun MainActivity.selectCanvasMode(mode: CanvasMode) {
    if(uiState.room?.let { it.guest }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    canvasView.changeMode(mode)
    writes.request(currentDoc)
    canvasView.invalidate()
    syncUiStateFromDoc()
}

internal fun MainActivity.selectPaperStyle(style: PaperStyle) = changeBackground(style, null)

internal fun MainActivity.applyTemplate() = changeBackground(currentDoc.design.style, currentDoc.design.template)

internal fun MainActivity.changeBackground(style: PaperStyle, artwork: String?) {
    if(uiState.room?.let { it.guest }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    val page = currentDoc.currentPage()
    if (page.pdfFileName != null || (currentDoc.design.coverPage && currentDoc.activePageIndex == 0)) return
    page.paperStyle = style
    page.artwork = artwork
    loadBackground()
    writes.request(currentDoc)
    canvasView.invalidate()
    syncUiStateFromDoc()
}

internal fun MainActivity.selectPaperTheme(theme: PaperTheme) {
    if(uiState.room?.let { it.guest }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    currentDoc.paperTheme = theme
    writes.request(currentDoc)
    canvasView.invalidate()
    syncUiStateFromDoc()
}

internal fun MainActivity.undo() { canvasView.undo() }
internal fun MainActivity.redo() { canvasView.redo() }
internal fun MainActivity.resetZoom() { canvasView.resetZoom() }

internal fun MainActivity.toggleBookmark() {
    currentDoc.currentPage().bookmarked = !currentDoc.currentPage().bookmarked
    writes.request(currentDoc)
    syncUiStateFromDoc()
}

internal fun MainActivity.navigatePage(delta: Int) {
    if(uiState.room?.let { it.guest && it.follow }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    uiState.compare?.let { changePane(it.active.ordinal,delta,null,false); return }
    val next = (currentDoc.activePageIndex + delta).coerceIn(0, currentDoc.pages.lastIndex)
    if (next == currentDoc.activePageIndex) return
    currentDoc.activePageIndex = next
    writes.request(currentDoc)
    loadActivePageIntoCanvas(resetView = false)
}

internal fun MainActivity.jumpToPage(idx: Int) {
    if(uiState.room?.let { it.guest && it.follow }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    if (idx !in currentDoc.pages.indices) return
    currentDoc.activePageIndex = idx
    writes.request(currentDoc)
    loadActivePageIntoCanvas(resetView = false)
}

internal fun MainActivity.addPage() {
    if(uiState.room?.let { it.guest }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    currentDoc.insertPage()
    writes.request(currentDoc)
    loadActivePageIntoCanvas(resetView = currentDoc.mode == CanvasMode.A4_PAGED)
}

internal fun MainActivity.pagePull(percent: Int) { uiState.pagePull = percent }
internal fun MainActivity.pullReleased() {
    if (currentDoc.mode == CanvasMode.A4_PAGED && currentDoc.design.pullToAdd &&
        currentDoc.activePageIndex == currentDoc.pages.lastIndex) onAddPage()
}

internal fun MainActivity.deletePage(idx: Int) {
    if(uiState.room?.let { it.guest }==true) {
        Toast.makeText(this,"当前页由房主管理",Toast.LENGTH_SHORT).show()
        return
    }
    if (currentDoc.pages.size <= 1 || idx !in currentDoc.pages.indices) return
    if (currentDoc.design.coverPage && (idx == 0 || currentDoc.pages.size <= 2)) return
    currentDoc.pages.removeAt(idx)
    if (currentDoc.activePageIndex > idx) currentDoc.activePageIndex--
    currentDoc.activePageIndex = currentDoc.activePageIndex.coerceIn(0, currentDoc.pages.lastIndex)
    writes.request(currentDoc)
    loadActivePageIntoCanvas(resetView = false)
}

internal fun MainActivity.selectNotebook(doc: NotebookDoc) {
    currentDoc = doc
    loadActivePageIntoCanvas(resetView = true)
}

internal fun MainActivity.createNotebook(count: Int) {
    val fresh = NotebookDoc(title = "数学笔记 ${count + 1}")
    writes.request(fresh)
    currentDoc = fresh
    loadActivePageIntoCanvas(resetView = true)
}

internal suspend fun MainActivity.duplicateNotebook(docId: String) {
    runCatching {
        val src = writes.pending(docId) ?: withContext(Dispatchers.IO) { repository.load(docId) }
        val cloned = src.copy(id = java.util.UUID.randomUUID().toString(), title = "${src.title} 副本")
        writes.request(cloned.snapshot())
        Toast.makeText(this, "已复制笔记本：${cloned.title}", Toast.LENGTH_SHORT).show()
    }.onFailure {
        Toast.makeText(this, "复制失败：${it.message}", Toast.LENGTH_SHORT).show()
    }
}

internal fun MainActivity.pruneUnusedGgb() {
    val protected = currentDoc.pages.flatMap { it.geogebras }.map { it.ggbFileName }.toSet() +
        canvasView.historyGgbKeys()
    lifecycleScope.launch(Dispatchers.IO) {
        runCatching { repository.pruneGgb(protected) }.onFailure {
            android.util.Log.w("MathBoard","Skipped GGB cleanup",it)
        }
    }
}

internal fun MainActivity.deleteNotebook(docId: String) {
    writes.delete(docId)
    pruneUnusedGgb()
}

internal fun MainActivity.renameNotebook(title: String, subject: String) {
    if (title.isNotEmpty()) currentDoc.title = title
    if (subject.isNotEmpty()) currentDoc.subject = subject
    writes.request(currentDoc)
    syncUiStateFromDoc()
}

internal suspend fun MainActivity.syncPush(url: String): String {
    lanSyncClient.saveServerUrl(url)
    return runCatching {
        lanSyncClient.pushNotebookJson(currentDoc.id, repository.serializeDocToJsonString(currentDoc))
    }.getOrElse { it.message ?: "上传失败" }
}

internal suspend fun MainActivity.syncPull(url: String): String {
    lanSyncClient.saveServerUrl(url)
    return runCatching {
        val target = currentDoc
        val revision = writes.version()
        val payload = lanSyncClient.pullNotebookJson(target.id)
        val pulled = withContext(Dispatchers.IO) {
            val json = org.json.JSONObject(payload)
            val incoming = repository.decodeBackup(json)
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
