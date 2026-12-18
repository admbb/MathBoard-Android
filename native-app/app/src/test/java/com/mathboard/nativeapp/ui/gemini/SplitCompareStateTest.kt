package com.mathboard.nativeapp.ui.gemini

import com.mathboard.nativeapp.model.NotePage
import com.mathboard.nativeapp.model.NotebookDoc
import org.junit.Assert.*
import org.junit.Test

class SplitCompareStateTest {
    @Test fun sameNotebookSharesIdentityAndKeepsIndependentPageAndViewport() {
        val original = NotebookDoc(pages = mutableListOf(NotePage(), NotePage()))
        val duplicate = original.copy(pages = original.pages.toMutableList())
        val state = SplitCompareState(original, duplicate, 0, 1)
        assertSame(state.left.doc, state.right.doc)
        state.right.panX = 15f
        state.setPage(SplitCompareState.Side.LEFT, 1)
        assertEquals(1, state.left.pageIndex)
        assertEquals(1, state.right.pageIndex)
        assertEquals(0f, state.left.panX, 0f)
        assertTrue(state.left.readOnly)
        assertFalse(state.right.readOnly)
        state.swap()
        assertEquals(15f, state.left.panX, 0f)
        assertEquals(SplitCompareState.Side.LEFT, state.active)
        state.swap()
        assertEquals(SplitCompareState.Side.RIGHT, state.active)
        assertSame(original, state.left.doc)
    }

    @Test fun documentChangesReuseOtherPaneAndClampPage() {
        val a = NotebookDoc()
        val b = NotebookDoc()
        val state = SplitCompareState(a, b)
        state.setDocument(SplitCompareState.Side.LEFT, b.copy(), 999)
        assertSame(b, state.left.doc)
        assertEquals(0, state.left.pageIndex)
    }
}
