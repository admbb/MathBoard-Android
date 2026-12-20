package com.mathboard.nativeapp.ui.gemini

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.NotebookDoc
import com.mathboard.nativeapp.model.PaperTheme

interface NotebookActions {
    suspend fun bookSummaries():List<com.mathboard.nativeapp.storage.BookSummary>
    fun selectBook(id:String,paneIndex:Int?=null)
    fun toggleCompare()
    fun swapPanes()
    fun copyAcross(whole: Boolean)
    fun changePane(i:Int, delta:Int, book:NotebookDoc?, lock:Boolean)
    fun onClearPageHandwriting()
    fun onJumpToPage(idx: Int)
    fun onAddPage()
    fun onDeletePage(idx: Int)
    fun onCurrentNotebook(): NotebookDoc
    fun onCreateNotebook(count: Int)
    suspend fun onDuplicateNotebook(docId: String)
    fun onDeleteNotebook(docId: String)
}

interface NotebookPanel {
    val pageIndex: Int
    val paperTheme: PaperTheme
    val insertWide: Boolean
    val insertPinned: Boolean
    fun closeNotebookPanel()
    @Composable fun cover(key: String, label: String, modifier: Modifier)
    @Composable fun preview(page: NotePage, theme: PaperTheme, index: Int)
}

interface ComparisonDesk {
    val panel: Boolean get() = false
    val fraction: Float
    fun adjust(value: Float)
    fun openReference(folder: Boolean)
    fun toggleProjection()
}
