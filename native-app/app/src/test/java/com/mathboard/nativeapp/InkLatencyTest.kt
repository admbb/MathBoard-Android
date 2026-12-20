package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.*
import com.mathboard.nativeapp.model.*
import org.junit.Assert.*
import org.junit.Test

class InkLatencyTest {
    private fun pen() = InkStroke(tool=ToolType.PEN, color=1, width=2f)

    @Test fun safeModeRestoresLongBatchedInputWithoutLoadingNativeInk() {
        val stroke = pen()
        repeat(2000) { n -> stroke.points.add(StrokePoint(n*.01f, 2f, .33f, .55f)) }
        val compact = stroke.copy(points = mutableListOf(), inkFormatVersion = 2,
            inkRecoveryB64 = JetpackInkBridge.backup(stroke.points))
        assertTrue(compact.inkRecoveryB64.length < 2000*16)
        val restored = JetpackInkBridge.expand(compact)
        assertEquals(stroke, restored)
        restored.points.clear()
        assertEquals(2000, stroke.points.size)
    }

    @Test fun damagedRecoveryIsNeverSilentlyImportedAsBlankInk() {
        val damaged = pen().copy(inkFormatVersion = 2, inkRecoveryB64 = "AQID")
        assertTrue(runCatching { JetpackInkBridge.expand(damaged) }.isFailure)
    }

    @Test fun keepsLegacyAndTransformedPiecesDistinct() {
        val legacy = pen()
        assertSame(legacy, JetpackInkBridge.expand(legacy))
        val cut = legacy.copy(inkMeshB64 = "AA==", inkFormatVersion = 2, meshWidth = 2f,
            inkRecoveryB64 = JetpackInkBridge.backup(listOf(StrokePoint(4f, 9f))))
        val restored = JetpackInkBridge.expand(cut)
        assertTrue(restored.hasCustomMesh)
        assertEquals(listOf(StrokePoint(4f, 9f)), restored.points)
        assertEquals(2, restored.inkFormatVersion)
    }

    @Test fun appendAndPageEditUndoInOrder() {
        val old = pen()
        val added = pen()
        val page = NotePage(strokes=mutableListOf(old,added))
        val undoInk = PageEdit.RemoveStroke(added.id)
        val beforeErase = PageEdit.Snapshot(snapshotPage(page))
        page.strokes.clear()
        val redoErase = beforeErase.applyTo(page)
        val redoInk = undoInk.applyTo(page)
        assertEquals(listOf(old),page.strokes)
        redoInk.applyTo(page)
        assertEquals(listOf(old,added),page.strokes)
        redoErase.applyTo(page)
        assertTrue(page.strokes.isEmpty())
    }
    @Test fun signatureSamplesConstantNumberOfPointsAndTracksEdits() {
        var reads = 0
        val points = object : AbstractMutableList<StrokePoint>() {
            override val size = 1000000
            override fun get(index: Int): StrokePoint { reads++; return StrokePoint(index.toFloat(), 2f) }
            override fun set(index: Int, element: StrokePoint): StrokePoint = error("immutable")
            override fun add(index: Int, element: StrokePoint) = error("immutable")
            override fun removeAt(index: Int): StrokePoint = error("immutable")
        }
        val s = pen().copy(points = points)
        val sig = JetpackInkMeshCache.fastSignature(s)
        assertEquals(3, reads)
        listOf(s.copy(version=2), s.copy(versionNonce=4), s.copy(meshX=3f), s.copy(meshWidth=5f),
            s.copy(inkMeshB64="ABCD"), s.copy(alpha=127), s.copy(width=5f), s.copy(color=4),
            s.copy(nibStyle=PenNibStyle.BALLPOINT), s.copy(tool=ToolType.PENCIL)).forEach {
            assertNotEquals(sig, JetpackInkMeshCache.fastSignature(it))
        }
        assertEquals(4, JetpackInkMeshCache.estimateKb(4,0))
        assertEquals(70, JetpackInkMeshCache.estimateKb(1024,4096))
        assertTrue(JetpackInkMeshCache.budgetKb in 16384..48000)
    }

    @Test fun threePageLruKeepsHotPagesAndInvalidatesOnlyTheEditedSlot() {
        val cache = StaticPageCache()
        val book = NotebookDoc(pages = MutableList(50) { NotePage() })
        fun show(index: Int) = cache.recordIfNeeded(book.pages[index],book,null,true,0) {}
        show(23); show(24); show(25)
        repeat(20) { show(24); show(25) }
        assertEquals(3,cache.recordings)
        cache.dirty(book.pages[24].id)
        show(25)
        assertEquals(3,cache.recordings)
        show(24); show(26); show(23)
        assertEquals(6,cache.recordings)
        assertEquals(3,cache.size)
        cache.release()
        assertEquals(0,cache.size)
    }

    @Test fun provisionalPageUpgradesOnceEvenWhenOffscreen() {
        val cache = StaticPageCache()
        val book = NotebookDoc(pages = MutableList(2) { NotePage() })
        val page = book.pages.first()
        cache.recordIfNeeded(page,book,null,true,0) { miss -> miss() }
        cache.recordIfNeeded(book.pages.last(),book,null,true,0) {}
        assertFalse(cache.invalidateProvisional(book.pages.last().id))
        assertTrue(cache.invalidateProvisional(page.id))
        assertFalse(cache.invalidateProvisional(page.id))
        repeat(5) { cache.recordIfNeeded(page,book,null,true,0) {} }
        assertEquals(3,cache.recordings)
    }

    @Test fun sameBookSharesMeshesUntilBothPanesClose() {
        val book = NotebookDoc()
        val copy = book.copy()
        val a = InkMeshStore.acquire(book)
        val b = InkMeshStore.acquire(book)
        val other = InkMeshStore.acquire(copy)
        assertSame(a, b)
        assertNotSame(a, other)
        InkMeshStore.release(book, b)
        val again = InkMeshStore.acquire(book)
        assertSame(a, again)
        InkMeshStore.release(book, again)
        InkMeshStore.release(book, a)
        val fresh = InkMeshStore.acquire(book)
        assertNotSame(a, fresh)
        InkMeshStore.release(book, fresh)
        InkMeshStore.release(copy, other)
    }
}
