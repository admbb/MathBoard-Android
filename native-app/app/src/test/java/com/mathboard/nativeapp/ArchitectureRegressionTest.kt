package com.mathboard.nativeapp

import com.mathboard.nativeapp.canvas.InkEraser
import com.mathboard.nativeapp.collab.CollabReconciler
import com.mathboard.nativeapp.model.*
import com.mathboard.nativeapp.storage.MediaBlobStore
import com.mathboard.nativeapp.storage.PagedStore
import com.mathboard.nativeapp.ui.gemini.WheelLayout
import com.mathboard.nativeapp.ui.gemini.dockKey
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class ArchitectureRegressionTest {
    @Test fun teachingPreferencesAndDockIdentitiesSurviveRestoration() {
        assertEquals(TeachingStage.MIDDLE, TeachingStage.restore(""))
        TeachingStage.entries.forEach { stage ->
            assertEquals(stage.cards, TeachingStage.restore(stage.name).cards)
        }
        ToolType.entries.forEach { tool ->
            assertEquals(tool.dockKey, ToolType.valueOf(tool.name).dockKey.dockKey)
        }
    }

    @Test fun oppositeWheelControlsStaySymmetricAtMultipleSizes() {
        for (radius in listOf(172f, 200f, 240f)) {
            for ((upper, lower) in listOf(0 to 4, 1 to 3, 5 to 8, 6 to 7, 9 to 10)) {
                val a = WheelLayout.quickPoint(upper, radius)
                val b = WheelLayout.quickPoint(lower, radius)
                assertEquals(a.x, b.x, .001f)
                assertEquals(a.y, -b.y, .001f)
                assertTrue(a.x > 0f && a.y < 0f)
            }
        }
    }

    @Test fun erasedFragmentsSurviveDiskAndReconnectIndependently() {
        val root = Files.createTempDirectory("ink-roundtrip").toFile()
        try {
            fun openStore() = PagedStore(root, MediaBlobStore(root.resolve("media")))
            val source = InkStroke(tool = ToolType.LINE, color = -1, width = 2f,
                points = mutableListOf(StrokePoint(0f, 0f), StrokePoint(100f, 0f)))
            val pieces = requireNotNull(InkEraser(50f, 0f, 10f).erase(source, EraserMode.PRECISION))
            val doc = NotebookDoc()
            doc.currentPage().strokes.addAll(pieces)
            openStore().save(doc)
            val page = openStore().load(doc.id).currentPage()
            assertEquals(pieces, page.strokes)
            val sender = CollabReconciler()
            val peer = CollabReconciler()
            val outgoing = NotePage(page.id)
            for (stroke in page.strokes) {
                outgoing.strokes.add(stroke)
                sender.appended(outgoing)
            }
            val updates = sender.missing(peer.vector())
            assertEquals(2, updates.size)
            updates.reversed().forEach { assertTrue(peer.merge(it)) }
            assertTrue(sender.missing(peer.vector()).isEmpty())
            updates.forEach { assertFalse(peer.merge(it)) }
        } finally {
            root.deleteRecursively()
        }
    }
}
