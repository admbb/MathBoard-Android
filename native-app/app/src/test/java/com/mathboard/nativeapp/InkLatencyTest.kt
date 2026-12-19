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
}
