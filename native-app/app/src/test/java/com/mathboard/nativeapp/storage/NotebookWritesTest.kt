package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue

class NotebookWritesTest {
    private val timers = mutableSetOf<Runnable>()
    private val posted = ConcurrentLinkedQueue<Runnable>()
    private val events = mutableListOf<String>()
    private val caller = Thread.currentThread()
    private var fail = false
    private val queue = NotebookWrites({
        check(Thread.currentThread() !== caller)
        if (fail) throw IllegalStateException("disk")
        events.add(it.title)
    }, { events.add("delete:$it") }, { emptyList() }, { task,delay ->
        if (delay == 0L) posted.add(task) else {
            assertEquals(800L,delay)
            timers.add(task)
        }
    }, { timers.remove(it) }, { events.add(it) })

    private fun drain() {
        queue.flush()
        while (true) (posted.poll() ?: return).run()
    }

    @Test fun burstAndTwoDocuments() {
        val book = NotebookDoc()
        repeat(100) { book.title = "v$it"; queue.request(book) }
        queue.request(NotebookDoc(title="other"))
        assertEquals(2,timers.size)
        assertTrue(events.isEmpty())
        drain()
        assertEquals(listOf("v99","other"),events)
        assertNull(queue.pending(book.id))
    }

    @Test fun deletionCancelsAndPreventsResurrection() {
        val doc = NotebookDoc()
        queue.request(doc)
        queue.delete(doc.id)
        queue.request(doc)
        drain()
        assertEquals(listOf("delete:"+doc.id),events)
    }

    @Test fun failedWriteRetainsChanges() {
        val doc = NotebookDoc(title="retry")
        fail = true
        queue.request(doc)
        drain()
        assertSame(doc,queue.pending(doc.id))
        fail = false
        drain()
        assertEquals(listOf("disk","retry"),events)
    }

    @Test fun detachedSnapshotKeepsCardsAndInk() {
        val doc = NotebookDoc()
        val page = doc.currentPage()
        page.geogebras.add(GeoGebraCard(x=1f,y=2f,title="original",ggbFileName="hash"))
        page.strokes.add(InkStroke(tool=ToolType.LINE,width=1f,color=0,points=mutableListOf(StrokePoint(1f,2f))))
        val copy = doc.snapshot()
        page.geogebras.first().title = "changed"
        page.strokes.first().points.clear()
        assertEquals("original",copy.currentPage().geogebras.first().title)
        assertEquals(1,copy.currentPage().strokes.first().points.size)
    }
}
