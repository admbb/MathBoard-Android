package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*

/** The inverse edit is created at undo time. Appending ink never copies the page. */
internal sealed interface PageEdit {
    fun applyTo(page: NotePage): PageEdit

    class Snapshot(val content: NotePage) : PageEdit {
        override fun applyTo(page: NotePage): PageEdit {
            val inverse = Snapshot(snapshotPage(page))
            restorePage(page, content)
            return inverse
        }
    }

    class RemoveStroke(private val id: String) : PageEdit {
        override fun applyTo(page: NotePage): PageEdit {
            val index = page.strokes.indexOfLast { it.id == id }
            if (index < 0) return this
            return InsertStroke(index, page.strokes.removeAt(index))
        }
    }

    class InsertStroke(private val index: Int, private val stroke: InkStroke) : PageEdit {
        override fun applyTo(page: NotePage): PageEdit {
            page.strokes.add(index.coerceAtMost(page.strokes.size), stroke)
            return RemoveStroke(stroke.id)
        }
    }
}
