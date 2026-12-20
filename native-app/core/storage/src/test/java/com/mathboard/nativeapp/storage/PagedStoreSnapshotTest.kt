package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class PagedStoreSnapshotTest {
    @get:Rule val temp = TemporaryFolder()
    private val encoded = mutableListOf<String>()
    private val codec = object : InkPageCodec {
        override fun compact(page: NotePage) = page.also { encoded.add(it.id) }
        override fun expand(page: NotePage) = page
    }
    private fun open() = PagedStore(temp.root, MediaBlobStore(temp.root.resolve("media"), codec))

    @Test fun firstSaveOnlyEncodesEditedPageAndKeepsOldPoint() {
        val doc = NotebookDoc(pages = MutableList(50) { NotePage() })
        doc.pages[17].strokes.add(InkStroke(tool = ToolType.PEN, color = 1, width = 2f,
            points = mutableListOf(StrokePoint(2f, 3f))))
        open().save(doc)
        val store = open()
        val live = store.load(doc.id)
        encoded.clear()
        live.pages[17].strokes.single().points[0] = StrokePoint(5f, 6f)
        store.save(live)
        assertEquals(listOf(live.pages[17].id), encoded)
        assertEquals(live, open().load(doc.id))
        assertEquals(doc, open().load(doc.id, previous = true))
    }

    @Test fun historyAndFailedLoadsLeaveActiveSnapshotUntouched() {
        val store = open()
        val doc = NotebookDoc(pages = mutableListOf(NotePage(), NotePage()))
        store.save(doc)
        val old = temp.root.resolve(doc.id).resolve("meta.json").readBytes()
        doc.pages[0].bookmarked = true
        store.save(doc)
        val live = store.load(doc.id)
        assertFalse(store.version(doc.id, old).pages[0].bookmarked)
        assertFalse(store.load(doc.id, previous = true).pages[0].bookmarked)
        assertNotNull(store.recoverCopy(doc.id))
        assertTrue(runCatching { store.load("missing") }.isFailure)
        encoded.clear()
        store.save(live.copy(title = "rename"))
        assertTrue(encoded.isEmpty())
    }

    @Test fun firstSaveSerializesOnlyEditedPage() {
        val store = open()
        val doc = NotebookDoc(pages = MutableList(50) { page ->
            NotePage(strokes = MutableList(201) { row ->
                InkStroke(tool = ToolType.PEN, width = 2f, color = 1,
                    points = MutableList(8) { x -> StrokePoint(x.toFloat(), row * 5f + page) })
            })
        })
        store.save(doc)
        val cold = open()
        encoded.clear()
        val loaded = cold.load(doc.id)
        val revisions = temp.root.resolve(doc.id).resolve("pages")
        val before = revisions.listFiles()!!.associate { it.name to it.lastModified() }
        val stroke = InkStroke(tool = ToolType.PEN, width = 2f, color = 1,
            points = mutableListOf(StrokePoint(34f, 52f)))
        loaded.pages.first().strokes.add(stroke)
        cold.save(loaded)
        assertEquals(1, encoded.size)
        assertEquals(before.size + 1, revisions.listFiles()!!.size)
        before.forEach { (name, time) -> assertEquals(time, revisions.resolve(name).lastModified()) }
        assertEquals(stroke, cold.load(doc.id).pages.first().strokes.last())
    }

    @Test fun firstSaveSeesInPlacePointMutation() {
        val store = open()
        val doc = NotebookDoc()
        doc.currentPage().strokes.add(InkStroke(tool = ToolType.PEN, width = 1f, color = 1,
            points = mutableListOf(StrokePoint(1f, 2f))))
        store.save(doc)
        val cold = open()
        encoded.clear()
        val loaded = cold.load(doc.id)
        loaded.currentPage().strokes.single().points[0] = StrokePoint(80f, 90f)
        cold.save(loaded)
        assertEquals(1, encoded.size)
        assertEquals(80f, cold.load(doc.id).currentPage().strokes.single().points.single().x)
    }

    @Test fun readingPreviousDoesNotReplaceLiveBaseline() {
        val store = open()
        val doc = NotebookDoc(pages = MutableList(10) { NotePage() })
        store.save(doc)
        doc.pages.first().bookmarked = true
        store.save(doc)
        val cold = open()
        encoded.clear()
        val live = cold.load(doc.id)
        assertFalse(cold.load(doc.id, previous = true).pages.first().bookmarked)
        live.pages.last().bookmarked = true
        cold.save(live)
        assertEquals(1, encoded.size)
        assertEquals(live, cold.load(doc.id))
    }
}
