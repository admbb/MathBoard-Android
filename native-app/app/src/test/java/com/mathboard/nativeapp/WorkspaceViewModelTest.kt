package com.mathboard.nativeapp

import androidx.lifecycle.SavedStateHandle
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.ui.gemini.SplitCompareState
import org.junit.Test
import org.junit.Assert.*

class WorkspaceViewModelTest {
    @Test fun copyRequiresAPairAndEventsPublishAfterEffects() {
        val vm = WorkspaceViewModel(SavedStateHandle())
        val book = NotebookDoc()
        vm.currentDoc = book
        vm.onEvent(WorkspaceEvent.Copy(false)) { error("no target") }
        vm.onEvent(WorkspaceEvent.Compare) {
            vm.comparison = SplitCompareState(book,book)
            ToolType.PEN
        }
        assertEquals(book.id, vm.ui.value?.leftId)
        vm.onEvent(WorkspaceEvent.Copy(false)) {
            vm.comparison!!.activate(SplitCompareState.Side.LEFT)
            ToolType.LASSO
        }
        assertEquals(SplitCompareState.Side.LEFT, vm.ui.value?.side)
        vm.onEvent(WorkspaceEvent.Compare) { vm.comparison = null; ToolType.PEN }
        assertNull(vm.ui.value?.side)
    }

    @Test fun restoresSharedBookAndIndependentPages() {
        val state = SavedStateHandle()
        val book = NotebookDoc(pages = MutableList(8) { NotePage() }, activePageIndex = 7)
        WorkspaceViewModel(state).apply {
            currentDoc = book
            comparison = SplitCompareState(book, book, 1, 7)
            checkpoint()
        }
        val restored = WorkspaceViewModel(state)
        var loads = 0
        restored.restore(null, { loads++; book.copy(activePageIndex = 0) }, { error("missing") })
        assertEquals(1, loads)
        val split = checkNotNull(restored.comparison)
        assertSame(split.left.doc, split.right.doc)
        assertEquals(7, restored.currentDoc.activePageIndex)
        assertEquals(1, split.left.pageIndex)
        assertEquals(7, split.right.pageIndex)
        assertTrue(split.left.readOnly)
    }

    @Test fun missingReferenceFallsBackToActiveBook() {
        val book = NotebookDoc()
        val state = SavedStateHandle()
        WorkspaceViewModel(state).apply {
            currentDoc = book
            comparison = SplitCompareState(NotebookDoc(), book)
            checkpoint()
        }
        val fresh = WorkspaceViewModel(state)
        fresh.restore(null, { if (it == book.id) book else null }, { error("missing") })
        assertSame(book, fresh.currentDoc)
        assertNull(fresh.comparison)
    }
}
