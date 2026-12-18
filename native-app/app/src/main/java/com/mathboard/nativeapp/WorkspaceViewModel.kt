package com.mathboard.nativeapp

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.compose.runtime.mutableStateOf
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.*
import com.mathboard.nativeapp.ui.gemini.SplitCompareState
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*

internal sealed interface WorkspaceEvent {
    data class Tool(val tool:ToolType):WorkspaceEvent
    data object Undo:WorkspaceEvent
    data object Redo:WorkspaceEvent
    data object Compare:WorkspaceEvent
    data object Swap:WorkspaceEvent
    data class Copy(val whole:Boolean):WorkspaceEvent
    data class Select(val doc:NotebookDoc):WorkspaceEvent
    data class Geo(val update:Boolean):WorkspaceEvent
    data class Pane(val index:Int,val delta:Int,val book:NotebookDoc?,val lock:Boolean):WorkspaceEvent
}
internal data class WorkspaceUiState(val id:String, val index:Int, val title:String,
    val side:SplitCompareState.Side?, val tool:ToolType, val leftId:String?, val rightId:String?)


/** Only IDs and page indices belong in the state bundle. Never store a View or bitmap here. */
internal class WorkspaceViewModel(private val state: SavedStateHandle) : ViewModel() {
    private val flow = MutableStateFlow<WorkspaceUiState?>(null)
    val ui = flow.asStateFlow()

    fun publish(tool:ToolType) {
        val split = comparison
        flow.value = WorkspaceUiState(currentDoc.id, currentDoc.activePageIndex,currentDoc.title,
            split?.active,tool,split?.left?.doc?.id,split?.right?.doc?.id)
    }

    // Host owns the Views. Never retain its effect handler after this dispatch.
    fun onEvent(event:WorkspaceEvent, effect:(WorkspaceEvent)->ToolType) {
        if ((event is WorkspaceEvent.Copy || event is WorkspaceEvent.Swap ||
             event is WorkspaceEvent.Pane) && comparison == null) return
        publish(effect(event))
    }

    lateinit var currentDoc: NotebookDoc
    var comparison: SplitCompareState? = null
    val editing = mutableStateOf<GeoGebraCard?>(null)
    val backgrounds = mutableMapOf<Int, Job>()
    var background: Job? = null
    private var writer: NotebookWrites? = null

    fun writes(repository: NotebookRepository, report: (String) -> Unit): NotebookWrites =
        writer ?: NotebookWrites(repository, error = report).also { writer = it }

    fun resume() { writer?.retryFailed() }

    fun detach() {
        background?.cancel()
        background = null
        backgrounds.values.forEach { it.cancel() }
        backgrounds.clear()
        writer?.close()
        writer = null
    }

    fun checkpoint() {
        state["activeDocId"] = currentDoc.id
        state["activePageIndex"] = currentDoc.activePageIndex
        val split = comparison
        state["compareEnabled"] = split != null
        if (split != null) {
            state["leftDocId"] = split.left.doc.id
            state["rightDocId"] = split.right.doc.id
            state["leftPageIndex"] = split.left.pageIndex
            state["rightPageIndex"] = split.right.pageIndex
            state["leftLocked"] = split.left.readOnly
            state["rightLocked"] = split.right.readOnly
            state["leftActive"] = split.active == SplitCompareState.Side.LEFT
        }
    }

    fun restore(preferred: String?, load: (String) -> NotebookDoc?, fallback: () -> NotebookDoc) {
        if (::currentDoc.isInitialized) return
        val last = state.get<String>("activeDocId")
        currentDoc = (preferred ?: last)?.let(load) ?: fallback()
        if (last != currentDoc.id) return
        state.get<Int>("activePageIndex")?.let {
            currentDoc.activePageIndex = it.coerceIn(0, currentDoc.pages.lastIndex)
        }
        if (state.get<Boolean>("compareEnabled") != true) return
        fun pane(key: String): NotebookDoc? {
            val id = state.get<String>(key) ?: return null
            return (if (id == currentDoc.id) currentDoc else load(id))?.takeIf { it.mode == CanvasMode.A4_PAGED }
        }
        val left = pane("leftDocId") ?: return
        val right = pane("rightDocId") ?: return
        comparison = SplitCompareState(left, right, state["leftPageIndex"] ?: 0, state["rightPageIndex"] ?: 0).apply {
            this.left.readOnly = state["leftLocked"] ?: true
            this.right.readOnly = state["rightLocked"] ?: false
            if (state.get<Boolean>("leftActive") == true) activate(SplitCompareState.Side.LEFT)
        }
    }
}
