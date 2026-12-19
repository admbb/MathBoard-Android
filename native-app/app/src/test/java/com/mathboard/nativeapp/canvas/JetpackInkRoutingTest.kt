package com.mathboard.nativeapp.canvas

import com.mathboard.nativeapp.model.*
import org.junit.Assert.assertEquals
import org.junit.Test

class JetpackInkRoutingTest {
    @Test fun onlyHandwritingUsesWetInk() {
        assertEquals(setOf(ToolType.PEN, ToolType.PENCIL, ToolType.HIGHLIGHTER),
            ToolType.entries.filter(JetpackInkBrushMapper::supports).toSet())
    }

    @Test fun registryAndStorage() {
        val samples = PencilGrade.entries.map {
            JetpackInkBrushRegistry.key(InkStroke(tool=ToolType.PENCIL,color=-1,width=2f,alpha=it.alpha))
        }
        assertEquals(listOf("pencil_2h","pencil_hb","pencil_2b","pencil_4b"), samples)
        if (!java.lang.Boolean.getBoolean("mathboard.ink.jvm")) return
        JetpackInkMeshCache.enabled = true
        try { nativeRoundTrip() } finally {
            JetpackInkMeshCache.clear()
            JetpackInkMeshCache.enabled = false
        }
    }

    private fun nativeRoundTrip() {
        val pen = InkStroke(tool=ToolType.PEN, color=-16777216, width=5f, nibStyle=PenNibStyle.BALLPOINT,
            points=MutableList(201) { StrokePoint(it.toFloat(), 100f, .7f, .25f) })
        for (grade in PencilGrade.entries) {
            val graphite = pen.copy(tool=ToolType.PENCIL, alpha=grade.alpha)
            checkNotNull(JetpackInkMeshCache.getOrBuild(graphite))
            check(JetpackInkBrushRegistry.key(graphite) == "pencil_" + grade.label.lowercase())
        }
        PenNibStyle.entries.forEach { checkNotNull(JetpackInkMeshCache.getOrBuild(pen.copy(nibStyle=it))) }
        val eraser = InkEraser(100f, 100f, 15f)
        check(eraser.erase(pen, EraserMode.STROKE)?.isEmpty() == true)
        val pieces = checkNotNull(eraser.erase(pen, EraserMode.PRECISION))
        check(pieces.size == 2 && pieces.all { it.hasCustomMesh })
        val page = NotePage(strokes=(pieces + pen).toMutableList())
        val compact = JetpackInkBridge.compact(page)
        check(compact.strokes.all { it.points.isEmpty() && it.inkInputsB64.isNotEmpty() })
        JetpackInkMeshCache.clear()
        val loaded = JetpackInkBridge.expand(compact)
        check(loaded == page)
        val gap = LassoRegion(listOf(StrokePoint(96f,96f), StrokePoint(104f,104f)), true)
        check(loaded.strokes.take(2).none { gap.hits(it) })
        check(gap.hits(loaded.strokes.last()))
        val left = loaded.strokes.minBy { it.points.last().x }
        val shifted = left.copy(points=left.points.mapTo(mutableListOf()) { it.copy(x=it.x*2+50,y=it.y*2) },
            width=left.width*2)
        check(LassoRegion(listOf(StrokePoint(80f,185f),StrokePoint(145f,185f),StrokePoint(110f,215f)),false).hits(shifted))
        val dir = kotlin.io.path.createTempDirectory("ink-jvm").toFile()
        try {
            val media = com.mathboard.nativeapp.storage.MediaBlobStore(dir)
            val doc = NotebookDoc(pages=mutableListOf(page))
            check(media.import(media.export(doc)) == doc)
            val bytes = media.bytes(page)
            check(media.decode(bytes) == page)
            println("v2 cut page " + bytes.size + " bytes")
        } finally { dir.deleteRecursively() }
    }
}
