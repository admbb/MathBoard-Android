package com.mathboard.nativeapp.storage

import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class NotebookWritesTest {
    private val timers = mutableSetOf<Runnable>()
    private val posted = ConcurrentLinkedQueue<Runnable>()
    private val events = mutableListOf<String>()
    private val caller = Thread.currentThread()
    private var fail = false
    private val snapshots = mutableListOf<NotebookDoc>()
    private val queue = NotebookWrites({
        check(Thread.currentThread() !== caller)
        if (fail) throw IllegalStateException("disk")
        snapshots.add(it)
        events.add(it.title)
    }, { events.add("delete:$it") }, { emptyList() }, { task,delay ->
        if (delay == 0L) posted.add(task) else {
            assertEquals(800L,delay)
            timers.add(task)
        }
    }, { timers.remove(it) }, { events.add(it) })

    @org.junit.After fun releaseQueue() = queue.close()

    @Test fun editsAcrossPanesDetachOnlyDirtyPages() {
        val book = NotebookDoc(pages=MutableList(3) { NotePage() })
        queue.request(book)
        drain()
        for (p in book.pages.take(2)) {
            p.bookmarked = true
            queue.requestPage(book,p)
        }
        drain()
        assertFalse(snapshots.first().pages.any { it.bookmarked })
        assertEquals(2,snapshots.last().pages.count { it.bookmarked })
        assertSame(snapshots.first().pages.last(),snapshots.last().pages.last())
    }

    private fun drain() {
        assertTrue(queue.flush())
        while (true) (posted.poll() ?: return).run()
    }

    @Test(timeout = 5000) fun timeoutLeavesWorkerRunningAndPreservesOrder() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val log = ConcurrentLinkedQueue<String>()
        val slow = NotebookWrites({
            started.countDown()
            check(release.await(4, TimeUnit.SECONDS))
            log.add(it.title)
        }, { log.add("delete") }, { emptyList() }, { task, delay ->
            if (delay > 0) task.run() else posted.add(task)
        }, {}, { log.add(it) })
        val book = NotebookDoc(title="first")
        slow.request(book)
        try {
            assertTrue(started.await(2, TimeUnit.SECONDS))
            book.title = "second"
            slow.request(book)
            slow.delete(book.id)
            assertFalse(slow.flush(30))
            assertTrue(log.isEmpty())
        } finally {
            release.countDown()
        }
        assertTrue(slow.flush())
        slow.close()
        assertEquals(listOf("first", "second", "delete"), log.toList())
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

    @Test fun appendedInkReusesFrozenHistoryAndOtherEditsStillDetach() {
        val doc = NotebookDoc()
        val page = doc.currentPage()
        page.strokes.add(InkStroke(tool=ToolType.PEN,width=1f,color=0,points=mutableListOf(StrokePoint(1f,2f))))
        queue.request(doc)
        drain()
        val original = snapshots.last().currentPage().strokes.first()
        val added = InkStroke(tool=ToolType.PEN,width=1f,color=0,points=mutableListOf(StrokePoint(3f,4f)))
        page.strokes.add(added)
        queue.requestPage(doc,page,appended=true)
        drain()
        val frozen = snapshots.last().currentPage()
        assertSame(original, frozen.strokes.first())
        added.points.clear()
        assertEquals(1, frozen.strokes.last().points.size)
        page.bookmarked = true
        queue.requestPage(doc,page)
        page.strokes.add(InkStroke(tool=ToolType.PEN,width=1f,color=0,points=mutableListOf(StrokePoint(5f,6f))))
        queue.requestPage(doc,page,appended=true)
        drain()
        assertTrue(snapshots.last().currentPage().bookmarked)
        assertEquals(3,snapshots.last().currentPage().strokes.size)
    }
}
