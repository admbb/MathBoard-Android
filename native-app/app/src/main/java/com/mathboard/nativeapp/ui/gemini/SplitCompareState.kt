package com.mathboard.nativeapp.ui.gemini

import com.mathboard.nativeapp.model.NotebookDoc

/** Each pane owns its viewport and page index. Equal document ids share the same model. */
internal class SplitCompareState(
    leftDoc: NotebookDoc,
    rightDoc: NotebookDoc,
    leftPage: Int = leftDoc.activePageIndex,
    rightPage: Int = rightDoc.activePageIndex
) {
    data class Pane(
        var doc: NotebookDoc,
        var pageIndex: Int,
        var zoom: Float = 1f,
        var panX: Float = 0f,
        var panY: Float = 0f,
        var readOnly: Boolean = false
    )
    enum class Side { LEFT, RIGHT }

    var left = Pane(leftDoc, safePage(leftDoc, leftPage), readOnly = true)
        private set
    var right = Pane(if (leftDoc.id == rightDoc.id) leftDoc else rightDoc,
        safePage(if (leftDoc.id == rightDoc.id) leftDoc else rightDoc, rightPage))
        private set
    var active = Side.RIGHT
        private set

    fun activate(side: Side) { active = side }

    fun setDocument(side: Side, doc: NotebookDoc, page: Int = doc.activePageIndex) {
        val other = if (side == Side.LEFT) right else left
        val shared = if (other.doc.id == doc.id) other.doc else doc
        val pane = if (side == Side.LEFT) left else right
        pane.doc = shared
        pane.pageIndex = safePage(shared, page)
        pane.zoom = 1f
        pane.panX = 0f
        pane.panY = 0f
    }

    fun setPage(side: Side, page: Int) {
        val pane = if (side == Side.LEFT) left else right
        pane.pageIndex = safePage(pane.doc, page)
    }

    fun swap() {
        val previous = left
        left = right
        right = previous
        active = if (active == Side.LEFT) Side.RIGHT else Side.LEFT
    }

    companion object {
        private fun safePage(doc: NotebookDoc, index: Int) =
            index.coerceIn(0, (doc.pages.size - 1).coerceAtLeast(0))
    }
}
